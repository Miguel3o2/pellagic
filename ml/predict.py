#!/usr/bin/env python3
"""Score one resume/posting pair with the offline Pelagic cross-encoder."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import torch
from transformers import AutoModelForSequenceClassification, AutoTokenizer

from common import describe_device, score_texts, select_device


ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MODEL = ROOT / "ml" / "models" / "pelagic-reranker"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Score one resume/posting pair with the offline reranker.",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--model", default=str(DEFAULT_MODEL))
    parser.add_argument("--resume", help="Path to a plain-text resume")
    parser.add_argument("--job", help="Path to a plain-text job description")
    parser.add_argument("--resume-text", help="Resume text supplied directly")
    parser.add_argument("--job-text", help="Job text supplied directly")
    parser.add_argument("--json", help="JSON file with `resume` and `job_text` fields, or a JSONL dataset")
    parser.add_argument("--json-index", type=int, default=None, help="Row index when --json is JSONL")
    parser.add_argument("--max-length", type=int, default=512)
    parser.add_argument("--device", default="auto")
    parser.add_argument("--fp16", dest="fp16", action="store_true", default=True)
    parser.add_argument("--no-fp16", dest="fp16", action="store_false")
    return parser.parse_args()


def resolve_path(value: str | Path) -> Path:
    path = Path(value).expanduser()
    if not path.is_absolute():
        path = ROOT / path
    return path.resolve()


def read_text(value: str | None) -> str | None:
    if value is None:
        return None
    return resolve_path(value).read_text(encoding="utf-8")


def main() -> int:
    args = parse_args()
    model_path = resolve_path(args.model)
    if not model_path.exists():
        raise FileNotFoundError(
            f"Model not found: {model_path}. Run `npm run ml:train` first."
        )

    if args.json:
        raw = resolve_path(args.json).read_text(encoding="utf-8")
        if args.json_index is not None:
            rows = [json.loads(line) for line in raw.splitlines() if line.strip()]
            if not 0 <= args.json_index < len(rows):
                raise SystemExit(
                    f"--json-index {args.json_index} is outside 0..{len(rows) - 1}"
                )
            payload = rows[args.json_index]
        else:
            payload = json.loads(raw)
        resume = str(payload["resume"])
        job_text = str(payload["job_text"])
    else:
        resume = args.resume_text if args.resume_text is not None else read_text(args.resume)
        job_text = args.job_text if args.job_text is not None else read_text(args.job)
        if resume is None or job_text is None:
            raise SystemExit(
                "Provide --resume/--job, --resume-text/--job-text, or --json."
            )

    device = select_device(args.device)
    fp16 = bool(args.fp16 and device.type == "cuda")
    tokenizer = AutoTokenizer.from_pretrained(model_path)
    model = AutoModelForSequenceClassification.from_pretrained(model_path)
    model.to(device)

    score, verdict = score_texts(
        model,
        tokenizer,
        resume,
        job_text,
        device,
        max_length=args.max_length,
        fp16=fp16,
    )
    print(
        json.dumps(
            {
                "score": round(score, 2),
                "verdict": verdict,
                "model": str(model_path),
                "device": describe_device(device),
                "fp16": fp16,
                "boundary": "Offline experiment only; the deterministic scorer is still the product guard.",
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
