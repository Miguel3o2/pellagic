#!/usr/bin/env python3
"""Evaluate a saved Pelagic reranker checkpoint on a held-out JSONL split."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import torch
from transformers import AutoModelForSequenceClassification, AutoTokenizer

from common import (
    bucket_for,
    compute_metrics,
    describe_device,
    format_metrics,
    load_jsonl,
    make_loader,
    predict_rows,
    select_device,
    split_rows,
    write_json,
    write_jsonl,
)


ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MODEL = ROOT / "ml" / "models" / "pelagic-reranker"
DEFAULT_DATA = ROOT / "ml" / "data" / "synthetic.jsonl"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Evaluate the offline Pelagic cross-encoder.",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--model", default=str(DEFAULT_MODEL))
    parser.add_argument("--data", default=str(DEFAULT_DATA))
    parser.add_argument("--split", default="test")
    parser.add_argument("--batch-size", type=int, default=16)
    parser.add_argument("--max-length", type=int, default=512)
    parser.add_argument("--device", default="auto")
    parser.add_argument("--fp16", dest="fp16", action="store_true", default=True)
    parser.add_argument("--no-fp16", dest="fp16", action="store_false")
    parser.add_argument("--limit", type=int, default=None)
    parser.add_argument("--output", default=None, help="Optional metrics JSON path")
    parser.add_argument("--predictions", default=None, help="Optional predictions JSONL path")
    return parser.parse_args()


def resolve_path(value: str | Path) -> Path:
    path = Path(value).expanduser()
    if not path.is_absolute():
        path = ROOT / path
    return path.resolve()


def main() -> int:
    args = parse_args()
    model_path = resolve_path(args.model)
    data_path = resolve_path(args.data)

    if not model_path.exists():
        raise FileNotFoundError(
            f"Model not found: {model_path}. Run `npm run ml:train` first."
        )
    if not data_path.exists():
        raise FileNotFoundError(
            f"Dataset not found: {data_path}. Run `npm run ml:generate` first."
        )

    rows = split_rows(load_jsonl(data_path), args.split)
    if not rows:
        raise ValueError(f"No rows with split={args.split!r} in {data_path}")
    if args.limit is not None:
        rows = rows[: args.limit]

    device = select_device(args.device)
    device_info = describe_device(device)
    fp16 = bool(args.fp16 and device.type == "cuda")
    print(f"device: {json.dumps(device_info, sort_keys=True)}", flush=True)

    tokenizer = AutoTokenizer.from_pretrained(model_path)
    model = AutoModelForSequenceClassification.from_pretrained(model_path)
    model.to(device)

    loader = make_loader(
        rows,
        tokenizer,
        args.batch_size,
        args.max_length,
        shuffle=False,
        num_workers=0,
        pin_memory=device.type == "cuda",
    )
    predictions, labels = predict_rows(model, loader, device, fp16)
    metrics = compute_metrics(
        predictions,
        labels,
        [row.get("verdict") for row in rows],
    )

    result = {
        "model": str(model_path),
        "data": str(data_path),
        "split": args.split,
        "device": device_info,
        "torch": torch.__version__,
        "cuda": torch.version.cuda,
        "fp16": fp16,
        "metrics": metrics,
        "label_source": "src/lib/evaluate.ts overall",
    }

    output_path = resolve_path(args.output) if args.output else model_path / "evaluation.json"
    write_json(output_path, result)
    print(format_metrics(metrics), flush=True)
    print(f"wrote metrics to {output_path}", flush=True)

    if args.predictions:
        prediction_path = resolve_path(args.predictions)
        write_jsonl(
            prediction_path,
            [
                {
                    "id": row.get("id"),
                    "group": row.get("group"),
                    "prediction": round(float(prediction), 4),
                    "label": round(float(label), 4),
                    "error": round(float(prediction - label), 4),
                    "verdict": row.get("verdict"),
                    "predicted_verdict": bucket_for(float(prediction)),
                }
                for row, prediction, label in zip(rows, predictions, labels)
            ],
        )
        print(f"wrote predictions to {prediction_path}", flush=True)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
