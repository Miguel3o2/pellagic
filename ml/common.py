"""Shared helpers for the offline Pelagic reranker harness.

The model is a small cross-encoder trained to agree with the deterministic
scorer on synthetic resume/posting pairs. Nothing in this module is imported by
the production API. It is deliberately a separate process and a separate
dependency set.
"""

from __future__ import annotations

import contextlib
import json
import math
from pathlib import Path
from typing import Any, Iterable, Sequence

import numpy as np
import torch
from torch.utils.data import DataLoader, Dataset
from transformers import AutoTokenizer


VERDICT_THRESHOLDS: tuple[tuple[float, str], ...] = (
    (82.0, "strong"),
    (70.0, "good"),
    (58.0, "fair"),
    (0.0, "weak"),
)


def bucket_for(score: float) -> str:
    """Match the TypeScript scorer's verdict thresholds exactly."""
    for threshold, name in VERDICT_THRESHOLDS:
        if score >= threshold:
            return name
    return "weak"


def load_jsonl(path: str | Path) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    source = Path(path)
    with source.open("r", encoding="utf-8") as handle:
        for line_number, line in enumerate(handle, 1):
            line = line.strip()
            if not line:
                continue
            try:
                rows.append(json.loads(line))
            except json.JSONDecodeError as exc:
                raise ValueError(f"{source}:{line_number}: invalid JSON: {exc}") from exc
    return rows


def split_rows(rows: Sequence[dict[str, Any]], split: str) -> list[dict[str, Any]]:
    return [row for row in rows if row.get("split") == split]


def label_summary(rows: Sequence[dict[str, Any]]) -> dict[str, float | int]:
    values = [float(row.get("label", 0.0)) for row in rows]
    if not values:
        return {"n": 0, "min": 0.0, "max": 0.0, "mean": 0.0}
    return {
        "n": len(values),
        "min": min(values),
        "max": max(values),
        "mean": float(np.mean(values)),
    }


class PairDataset(Dataset):
    """A resume/posting pair and its scorer label (0-100)."""

    def __init__(self, rows: Sequence[dict[str, Any]]) -> None:
        self.rows = list(rows)

    def __len__(self) -> int:
        return len(self.rows)

    def __getitem__(self, index: int) -> tuple[str, str, float]:
        row = self.rows[index]
        label = float(row.get("label", 0.0)) / 100.0
        return str(row.get("resume", "")), str(row.get("job_text", "")), label


def make_collate_fn(tokenizer: Any, max_length: int):
    def collate(batch: Sequence[tuple[str, str, float]]) -> dict[str, torch.Tensor]:
        resumes, jobs, labels = zip(*batch)
        encoded = tokenizer(
            list(resumes),
            list(jobs),
            truncation=True,
            max_length=max_length,
            padding=True,
            return_tensors="pt",
        )
        encoded["labels"] = torch.tensor(labels, dtype=torch.float32)
        return encoded

    return collate


def make_loader(
    rows: Sequence[dict[str, Any]],
    tokenizer: Any,
    batch_size: int,
    max_length: int,
    *,
    shuffle: bool,
    num_workers: int = 0,
    pin_memory: bool = False,
) -> DataLoader:
    dataset = PairDataset(rows)
    return DataLoader(
        dataset,
        batch_size=batch_size,
        shuffle=shuffle,
        collate_fn=make_collate_fn(tokenizer, max_length),
        num_workers=num_workers,
        pin_memory=pin_memory,
    )


def model_inputs(batch: dict[str, torch.Tensor]) -> dict[str, torch.Tensor]:
    # Keep the pair encoder input explicit. token_type_ids is unnecessary for a
    # cross-encoder and some checkpoints do not accept it.
    return {key: value for key, value in batch.items() if key in ("input_ids", "attention_mask")}


def batch_to_device(
    batch: dict[str, torch.Tensor],
    device: torch.device,
    *,
    non_blocking: bool = False,
) -> dict[str, torch.Tensor]:
    return {key: value.to(device, non_blocking=non_blocking) for key, value in batch.items()}


def select_device(requested: str = "auto") -> torch.device:
    if requested == "auto":
        return torch.device("cuda" if torch.cuda.is_available() else "cpu")
    device = torch.device(requested)
    if device.type == "cuda" and not torch.cuda.is_available():
        raise RuntimeError(
            "CUDA was requested, but torch.cuda.is_available() is false. "
            "Install the CUDA wheel from ml/setup.ps1 and check the NVIDIA driver."
        )
    return device


def describe_device(device: torch.device) -> dict[str, Any]:
    if device.type == "cuda":
        index = device.index if device.index is not None else 0
        properties = torch.cuda.get_device_properties(index)
        return {
            "type": "cuda",
            "index": index,
            "name": torch.cuda.get_device_name(index),
            "capability": f"{properties.major}.{properties.minor}",
            "total_memory_mib": round(properties.total_memory / (1024**2)),
            "torch_cuda": torch.version.cuda,
        }
    return {"type": "cpu", "name": "CPU"}


@contextlib.contextmanager
def autocast_context(device: torch.device, enabled: bool):
    if device.type == "cuda" and enabled:
        with torch.amp.autocast("cuda", dtype=torch.float16):
            yield
    else:
        yield


def make_grad_scaler(device: torch.device, enabled: bool):
    if device.type != "cuda" or not enabled:
        return None
    try:
        return torch.amp.GradScaler("cuda", enabled=True)
    except (AttributeError, TypeError):
        return torch.cuda.amp.GradScaler(enabled=True)


def _rankdata(values: np.ndarray) -> np.ndarray:
    values = np.asarray(values, dtype=np.float64)
    if values.size == 0:
        return values
    order = np.argsort(values, kind="mergesort")
    ranks = np.empty(values.size, dtype=np.float64)
    ranks[order] = np.arange(1, values.size + 1, dtype=np.float64)
    sorted_values = values[order]

    i = 0
    while i < values.size:
        j = i
        while j + 1 < values.size and sorted_values[j + 1] == sorted_values[i]:
            j += 1
        if j > i:
            ranks[order[i : j + 1]] = (i + j + 2) / 2.0
        i = j + 1
    return ranks


def _correlation(left: Sequence[float], right: Sequence[float]) -> float:
    a = np.asarray(left, dtype=np.float64)
    b = np.asarray(right, dtype=np.float64)
    if a.size < 2 or b.size < 2:
        return 0.0
    if float(np.std(a)) == 0.0 or float(np.std(b)) == 0.0:
        return 0.0
    return float(np.corrcoef(a, b)[0, 1])


def compute_metrics(
    predictions: Sequence[float],
    labels: Sequence[float],
    verdicts: Sequence[str | None] | None = None,
) -> dict[str, Any]:
    preds = np.asarray(predictions, dtype=np.float64)
    truth = np.asarray(labels, dtype=np.float64)
    if preds.size != truth.size:
        raise ValueError(f"prediction/label length mismatch: {preds.size} vs {truth.size}")
    if preds.size == 0:
        return {"n": 0}

    errors = preds - truth
    metrics: dict[str, Any] = {
        "n": int(preds.size),
        "mae": float(np.mean(np.abs(errors))),
        "rmse": float(math.sqrt(float(np.mean(errors**2)))),
        "pearson": _correlation(preds, truth),
        "spearman": _correlation(_rankdata(preds), _rankdata(truth)),
        "within_5": float(np.mean(np.abs(errors) <= 5.0)),
        "within_10": float(np.mean(np.abs(errors) <= 10.0)),
        "label_mean": float(np.mean(truth)),
        "prediction_mean": float(np.mean(preds)),
        "label_min": float(np.min(truth)),
        "label_max": float(np.max(truth)),
    }

    if verdicts is not None:
        predicted_verdicts = [bucket_for(float(score)) for score in preds]
        comparable = [
            (predicted, actual)
            for predicted, actual in zip(predicted_verdicts, verdicts)
            if actual is not None
        ]
        if comparable:
            metrics["verdict_accuracy"] = float(
                np.mean([predicted == actual for predicted, actual in comparable])
            )
            metrics["verdict_n"] = len(comparable)

    return metrics


def format_metrics(metrics: dict[str, Any]) -> str:
    parts: list[str] = []
    for key, value in metrics.items():
        if isinstance(value, float):
            parts.append(f"{key}={value:.4f}")
        else:
            parts.append(f"{key}={value}")
    return " ".join(parts)


@torch.no_grad()
def predict_rows(
    model: torch.nn.Module,
    loader: DataLoader,
    device: torch.device,
    fp16: bool,
) -> tuple[list[float], list[float]]:
    model.eval()
    predictions: list[float] = []
    labels: list[float] = []

    for batch in loader:
        batch = dict(batch)
        label_tensor = batch.pop("labels", None)
        batch = batch_to_device(model_inputs(batch), device)
        with autocast_context(device, fp16):
            logits = model(**batch).logits.reshape(-1)
        # The head is trained as a linear regression, so clamp the raw output to
        # the scorer's 0-100 range instead of pushing it through a sigmoid.
        predictions.extend(
            (torch.clamp(logits, 0.0, 1.0).float().cpu().numpy() * 100.0).tolist()
        )
        if label_tensor is not None:
            labels.extend((label_tensor.numpy() * 100.0).tolist())

    return predictions, labels


@torch.no_grad()
def score_texts(
    model: torch.nn.Module,
    tokenizer: Any,
    resume: str,
    job_text: str,
    device: torch.device,
    *,
    max_length: int = 512,
    fp16: bool = True,
) -> tuple[float, str]:
    model.eval()
    encoded = tokenizer(
        resume,
        job_text,
        truncation=True,
        max_length=max_length,
        padding=True,
        return_tensors="pt",
    )
    encoded = batch_to_device(model_inputs(encoded), device)
    with autocast_context(device, fp16):
        logits = model(**encoded).logits.reshape(-1)[0]
    score = float(torch.clamp(logits, 0.0, 1.0).float().cpu().item() * 100.0)
    return score, bucket_for(score)


def write_json(path: str | Path, payload: Any) -> None:
    destination = Path(path)
    destination.parent.mkdir(parents=True, exist_ok=True)
    with destination.open("w", encoding="utf-8") as handle:
        json.dump(payload, handle, indent=2, sort_keys=False)
        handle.write("\n")


def write_jsonl(path: str | Path, rows: Iterable[dict[str, Any]]) -> None:
    destination = Path(path)
    destination.parent.mkdir(parents=True, exist_ok=True)
    with destination.open("w", encoding="utf-8") as handle:
        for row in rows:
            handle.write(json.dumps(row, ensure_ascii=False) + "\n")
