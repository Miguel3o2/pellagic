#!/usr/bin/env python3
"""Fine-tune a small cross-encoder to agree with the deterministic scorer.

This is an offline distillation/evaluation harness, not a production model.
Training data is synthetic; the label is ``src/lib/evaluate.ts``'s ``overall``
score. The scorer stays the guard and the product keeps using it.

The default model (cross-encoder/ms-marco-MiniLM-L-6-v2, ~22M parameters) fits a
6 GB GTX 1660 Ti with fp16, batch 8, gradient accumulation, and max_length 512.
"""

from __future__ import annotations

import argparse
import json
import math
import random
import sys
import time
from pathlib import Path
from typing import Any

import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
from torch.optim import AdamW
from transformers import (
    AutoModelForSequenceClassification,
    AutoTokenizer,
    get_linear_schedule_with_warmup,
)

from common import (
    autocast_context,
    batch_to_device,
    bucket_for,
    compute_metrics,
    describe_device,
    format_metrics,
    label_summary,
    load_jsonl,
    make_grad_scaler,
    make_loader,
    model_inputs,
    predict_rows,
    select_device,
    split_rows,
    write_json,
    write_jsonl,
)


ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DATA = ROOT / "ml" / "data" / "synthetic.jsonl"
DEFAULT_OUTPUT = ROOT / "ml" / "models" / "pelagic-reranker"
DEFAULT_MODEL = "cross-encoder/ms-marco-MiniLM-L-6-v2"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Train the offline Pelagic cross-encoder reranker.",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--data", default=str(DEFAULT_DATA), help="JSONL dataset")
    parser.add_argument("--model", default=DEFAULT_MODEL, help="Base checkpoint")
    parser.add_argument("--output", default=None, help="Checkpoint directory")
    parser.add_argument("--epochs", type=int, default=3)
    parser.add_argument("--batch-size", type=int, default=8)
    parser.add_argument("--grad-accum", type=int, default=4)
    parser.add_argument("--max-length", type=int, default=512)
    parser.add_argument("--lr", type=float, default=2e-5)
    parser.add_argument(
        "--head-lr-mult",
        type=float,
        default=5.0,
        help="Learning-rate multiplier for the reinitialized regression head",
    )
    parser.add_argument("--weight-decay", type=float, default=0.01)
    parser.add_argument("--warmup-ratio", type=float, default=0.1)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--device", default="auto", help="auto, cuda, cuda:0, or cpu")
    parser.add_argument("--fp16", dest="fp16", action="store_true", default=True)
    parser.add_argument("--no-fp16", dest="fp16", action="store_false")
    parser.add_argument("--num-workers", type=int, default=0)
    parser.add_argument("--log-every", type=int, default=25)
    parser.add_argument("--val-split", default="val")
    parser.add_argument("--test-split", default="test")
    parser.add_argument("--max-train", type=int, default=None)
    parser.add_argument("--max-eval", type=int, default=None)
    parser.add_argument("--smoke", action="store_true", help="Short GPU verification run")
    return parser.parse_args()


def set_seed(seed: int) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    if torch.cuda.is_available():
        torch.cuda.manual_seed_all(seed)


def resolve_path(value: str | Path) -> Path:
    path = Path(value).expanduser()
    if not path.is_absolute():
        path = ROOT / path
    return path.resolve()


def prepare_rows(args: argparse.Namespace) -> tuple[list[dict[str, Any]], list[dict[str, Any]], list[dict[str, Any]]]:
    data_path = resolve_path(args.data)
    if not data_path.exists():
        raise FileNotFoundError(
            f"Dataset not found: {data_path}. Run `npm run ml:generate` first."
        )

    rows = load_jsonl(data_path)
    train_rows = split_rows(rows, "train")
    val_rows = split_rows(rows, args.val_split)
    test_rows = split_rows(rows, args.test_split)

    if not val_rows:
        print(f"No {args.val_split!r} split found; using the test split for validation.", flush=True)
        val_rows = list(test_rows)
    if not test_rows:
        print(f"No {args.test_split!r} split found; using the validation split for testing.", flush=True)
        test_rows = list(val_rows)

    if not train_rows:
        raise ValueError("The dataset has no train split.")
    if not val_rows:
        raise ValueError("The dataset has no validation or test split.")

    if args.max_train is not None:
        train_rows = train_rows[: args.max_train]
    if args.max_eval is not None:
        val_rows = val_rows[: args.max_eval]
        test_rows = test_rows[: args.max_eval]

    return train_rows, val_rows, test_rows


def print_split(name: str, rows: list[dict[str, Any]]) -> None:
    summary = label_summary(rows)
    print(
        f"{name}: n={summary['n']} label_min={summary['min']:.1f} "
        f"label_max={summary['max']:.1f} label_mean={summary['mean']:.2f}",
        flush=True,
    )


def initialize_regression_head(model: torch.nn.Module, mean_label: float) -> bool:
    """Give the new linear regression head a sane starting point.

    The base checkpoint's head was trained for MS MARCO binary relevance and can
    sit near a saturated sigmoid. Reinitializing the head and setting its bias to
    the mean label starts the model at the dataset's mean instead of at 0 or 1,
    which keeps the MSE gradient useful from the first step. The encoder stays
    pretrained.
    """
    mean_label = min(0.95, max(0.05, float(mean_label)))
    bias = mean_label
    classifier = getattr(model, "classifier", None)
    if isinstance(classifier, nn.Linear):
        nn.init.normal_(classifier.weight, mean=0.0, std=0.02)
        nn.init.constant_(classifier.bias, bias)
        return True

    # A few checkpoints wrap the linear layer. Handle the common wrappers
    # without guessing at arbitrary architectures.
    for name in ("score", "classification_head"):
        module = getattr(model, name, None)
        if isinstance(module, nn.Linear):
            nn.init.normal_(module.weight, mean=0.0, std=0.02)
            nn.init.constant_(module.bias, bias)
            return True
        if isinstance(module, nn.Sequential):
            for child in reversed(list(module.modules())):
                if isinstance(child, nn.Linear):
                    nn.init.normal_(child.weight, mean=0.0, std=0.02)
                    nn.init.constant_(child.bias, bias)
                    return True
    return False


def main() -> int:
    args = parse_args()

    if args.smoke:
        args.epochs = min(args.epochs, 1)
        args.max_train = args.max_train or 128
        args.max_eval = args.max_eval or 64
        args.max_length = min(args.max_length, 128)
        args.batch_size = min(args.batch_size, 8)
        args.log_every = min(args.log_every, 10)
        if args.output is None:
            args.output = str(ROOT / "ml" / "runs" / "smoke-reranker")

    output_dir = resolve_path(args.output or DEFAULT_OUTPUT)
    output_dir.mkdir(parents=True, exist_ok=True)

    set_seed(args.seed)
    train_rows, val_rows, test_rows = prepare_rows(args)
    print_split("train", train_rows)
    print_split("val", val_rows)
    print_split("test", test_rows)

    device = select_device(args.device)
    device_info = describe_device(device)
    print(f"device: {json.dumps(device_info, sort_keys=True)}", flush=True)
    if device.type == "cuda":
        torch.backends.cudnn.benchmark = True
    else:
        print(
            "WARNING: no CUDA device is active. This will run on CPU and will be slow. "
            "Use `npm run ml:setup` and `--device cuda` to use the GTX 1660 Ti.",
            flush=True,
        )

    fp16 = bool(args.fp16 and device.type == "cuda")
    if args.fp16 and not fp16:
        print("WARNING: fp16 is disabled because the selected device is not CUDA.", flush=True)

    print(f"loading tokenizer: {args.model}", flush=True)
    tokenizer = AutoTokenizer.from_pretrained(args.model)

    print(f"loading model: {args.model}", flush=True)
    model = AutoModelForSequenceClassification.from_pretrained(
        args.model,
        num_labels=1,
        problem_type="regression",
    )
    model.to(device)

    train_label_mean = float(label_summary(train_rows)["mean"]) / 100.0
    head_initialized = initialize_regression_head(model, train_label_mean)
    print(
        f"regression head initialized={head_initialized} "
        f"target_mean={train_label_mean:.3f}",
        flush=True,
    )

    if device.type == "cuda":
        print(
            f"GPU memory after load: {torch.cuda.memory_allocated() / (1024**2):.0f} MiB",
            flush=True,
        )

    train_loader = make_loader(
        train_rows,
        tokenizer,
        args.batch_size,
        args.max_length,
        shuffle=True,
        num_workers=args.num_workers,
        pin_memory=device.type == "cuda",
    )
    val_loader = make_loader(
        val_rows,
        tokenizer,
        max(1, args.batch_size * 2),
        args.max_length,
        shuffle=False,
        num_workers=args.num_workers,
        pin_memory=device.type == "cuda",
    )
    test_loader = make_loader(
        test_rows,
        tokenizer,
        max(1, args.batch_size * 2),
        args.max_length,
        shuffle=False,
        num_workers=args.num_workers,
        pin_memory=device.type == "cuda",
    )

    head_parameters = [
        parameter
        for name, parameter in model.named_parameters()
        if name.startswith("classifier.")
    ]
    encoder_parameters = [
        parameter
        for name, parameter in model.named_parameters()
        if not name.startswith("classifier.")
    ]
    if head_parameters:
        optimizer = AdamW(
            [
                {"params": encoder_parameters, "lr": args.lr},
                {"params": head_parameters, "lr": args.lr * args.head_lr_mult},
            ],
            weight_decay=args.weight_decay,
        )
    else:
        optimizer = AdamW(model.parameters(), lr=args.lr, weight_decay=args.weight_decay)

    updates_per_epoch = max(1, math.ceil(len(train_loader) / max(1, args.grad_accum)))
    total_steps = max(1, updates_per_epoch * args.epochs)
    warmup_steps = int(total_steps * args.warmup_ratio)
    scheduler = get_linear_schedule_with_warmup(
        optimizer,
        num_warmup_steps=warmup_steps,
        num_training_steps=total_steps,
    )
    scaler = make_grad_scaler(device, fp16)

    config = {
        "model": args.model,
        "data": str(resolve_path(args.data)),
        "output": str(output_dir),
        "epochs": args.epochs,
        "batch_size": args.batch_size,
        "grad_accum": args.grad_accum,
        "effective_batch_size": args.batch_size * args.grad_accum,
        "max_length": args.max_length,
        "lr": args.lr,
        "head_lr_mult": args.head_lr_mult,
        "head_initialized": head_initialized,
        "head_parameter_tensors": len(head_parameters),
        "train_label_mean": train_label_mean,
        "weight_decay": args.weight_decay,
        "warmup_ratio": args.warmup_ratio,
        "seed": args.seed,
        "device": device_info,
        "fp16": fp16,
        "train_rows": len(train_rows),
        "val_rows": len(val_rows),
        "test_rows": len(test_rows),
        "updates_per_epoch": updates_per_epoch,
        "total_steps": total_steps,
        "smoke": bool(args.smoke),
    }
    write_json(output_dir / "training_config.json", config)

    history: list[dict[str, Any]] = []
    best_val_mae = float("inf")
    best_epoch = 0
    global_step = 0

    for epoch in range(1, args.epochs + 1):
        model.train()
        running_loss = 0.0
        seen = 0
        epoch_started = time.time()
        optimizer.zero_grad(set_to_none=True)

        for step, batch in enumerate(train_loader, 1):
            batch = dict(batch)
            labels = batch.pop("labels").to(device, non_blocking=True)
            batch = batch_to_device(model_inputs(batch), device, non_blocking=True)

            with autocast_context(device, fp16):
                logits = model(**batch).logits.reshape(-1)
                # Linear regression on the normalized 0-1 score. The inference
                # path clamps to the same range; there is no sigmoid to saturate.
                predicted_scores = logits.float()
                loss = F.mse_loss(predicted_scores, labels.float())

            scaled_loss = loss / max(1, args.grad_accum)
            if scaler is not None:
                scaler.scale(scaled_loss).backward()
            else:
                scaled_loss.backward()

            running_loss += float(loss.detach().cpu()) * labels.size(0)
            seen += labels.size(0)

            should_step = step % max(1, args.grad_accum) == 0 or step == len(train_loader)
            if should_step:
                if scaler is not None:
                    scaler.unscale_(optimizer)
                torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
                if scaler is not None:
                    scaler.step(optimizer)
                    scaler.update()
                else:
                    optimizer.step()
                scheduler.step()
                optimizer.zero_grad(set_to_none=True)
                global_step += 1

            if step % max(1, args.log_every) == 0 or step == len(train_loader):
                print(
                    f"epoch {epoch} step {step}/{len(train_loader)} "
                    f"loss={running_loss / max(1, seen):.4f} "
                    f"lr={scheduler.get_last_lr()[0]:.2e} "
                    f"step_updates={global_step}",
                    flush=True,
                )

        train_loss = running_loss / max(1, seen)
        val_predictions, val_labels = predict_rows(model, val_loader, device, fp16)
        val_metrics = compute_metrics(
            val_predictions,
            val_labels,
            [row.get("verdict") for row in val_rows],
        )
        elapsed = time.time() - epoch_started
        print(
            f"epoch {epoch}: train_loss={train_loss:.4f} "
            f"val_mae={val_metrics.get('mae', 0.0):.3f} "
            f"val_rmse={val_metrics.get('rmse', 0.0):.3f} "
            f"val_spearman={val_metrics.get('spearman', 0.0):.3f} "
            f"val_verdict_accuracy={val_metrics.get('verdict_accuracy', 0.0):.3f} "
            f"seconds={elapsed:.1f}",
            flush=True,
        )

        history.append(
            {
                "epoch": epoch,
                "train_loss": train_loss,
                "val": val_metrics,
                "seconds": elapsed,
            }
        )
        write_json(output_dir / "history.json", history)

        if val_metrics.get("mae", float("inf")) < best_val_mae:
            best_val_mae = float(val_metrics["mae"])
            best_epoch = epoch
            model.save_pretrained(output_dir)
            tokenizer.save_pretrained(output_dir)
            print(f"saved best checkpoint to {output_dir}", flush=True)

    if best_epoch == 0:
        model.save_pretrained(output_dir)
        tokenizer.save_pretrained(output_dir)
        best_epoch = args.epochs
    else:
        # Reload the best validation checkpoint before the held-out test pass.
        model = AutoModelForSequenceClassification.from_pretrained(output_dir)
        model.to(device)

    test_predictions, test_labels = predict_rows(model, test_loader, device, fp16)
    test_metrics = compute_metrics(
        test_predictions,
        test_labels,
        [row.get("verdict") for row in test_rows],
    )
    best_val = history[best_epoch - 1]["val"] if 0 < best_epoch <= len(history) else None

    result = {
        "model": args.model,
        "output": str(output_dir),
        "device": device_info,
        "torch": torch.__version__,
        "cuda": torch.version.cuda,
        "fp16": fp16,
        "best_epoch": best_epoch,
        "best_val": best_val,
        "test": test_metrics,
        "config": config,
        "history": history,
        "label_source": "src/lib/evaluate.ts overall",
        "dataset_source": "synthetic templates; no customer or real-person data",
        "boundary": (
            "Offline distillation baseline only. The deterministic scorer remains the "
            "label and the guard. This checkpoint is not called by the API."
        ),
    }
    write_json(output_dir / "metrics.json", result)

    prediction_rows = []
    for row, prediction, label in zip(test_rows, test_predictions, test_labels):
        prediction_rows.append(
            {
                "id": row.get("id"),
                "group": row.get("group"),
                "prediction": round(float(prediction), 4),
                "label": round(float(label), 4),
                "error": round(float(prediction - label), 4),
                "verdict": row.get("verdict"),
                "predicted_verdict": bucket_for(float(prediction)),
            }
        )
    write_jsonl(output_dir / "test_predictions.jsonl", prediction_rows)

    print("test: " + format_metrics(test_metrics), flush=True)
    print(f"wrote metrics to {output_dir / 'metrics.json'}", flush=True)
    print(f"wrote predictions to {output_dir / 'test_predictions.jsonl'}", flush=True)
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        print("interrupted", file=sys.stderr)
        raise SystemExit(130)
