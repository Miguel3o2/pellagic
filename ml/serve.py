#!/usr/bin/env python3
"""Expose the offline Pelagic reranker as a small HTTP sidecar.

This is optional. The deterministic scorer remains the product's score and
guard; the sidecar returns an advisory signal only. It loads the checkpoint from
``ml/models/pelagic-reranker`` by default, keeps it in memory, and never writes a
request body to disk or to the log.

The server binds to loopback by default. If it is reachable by anything other
than the local backend, set ``--token`` (and the matching backend token) so a
random process cannot spend GPU time or send documents through it.
"""

from __future__ import annotations

import argparse
import hmac
import json
import os
import sys
import threading
import time
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any

import torch
from transformers import AutoModelForSequenceClassification, AutoTokenizer

from common import describe_device, score_texts, select_device


ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MODEL = ROOT / "ml" / "models" / "pelagic-reranker"
BOUNDARY = (
    "Advisory only. The deterministic scorer remains the product's score and "
    "guard; this model was trained on synthetic data."
)


class Runtime:
    def __init__(
        self,
        model: torch.nn.Module,
        tokenizer: Any,
        device: torch.device,
        model_name: str,
        max_length: int,
        max_chars: int,
        max_body_bytes: int,
        token: str,
        fp16: bool,
    ) -> None:
        self.model = model
        self.tokenizer = tokenizer
        self.device = device
        self.model_name = model_name
        self.max_length = max_length
        self.max_chars = max_chars
        self.max_body_bytes = max_body_bytes
        self.token = token
        self.fp16 = fp16
        self.lock = threading.Lock()


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Serve the Pelagic cross-encoder reranker over HTTP.",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument(
        "--model",
        default=os.environ.get("RERANKER_MODEL", str(DEFAULT_MODEL)),
        help="Checkpoint directory",
    )
    parser.add_argument(
        "--host",
        default=os.environ.get("RERANKER_HOST", "127.0.0.1"),
        help="Bind address",
    )
    parser.add_argument("--port", type=int, default=int(os.environ.get("RERANKER_PORT", "8090")))
    parser.add_argument(
        "--device",
        default=os.environ.get("RERANKER_DEVICE", "auto"),
        help="auto, cuda, cuda:0, or cpu",
    )
    parser.add_argument("--max-length", type=int, default=512)
    parser.add_argument("--max-chars", type=int, default=40_000, help="Maximum resume + posting characters")
    parser.add_argument("--max-body-bytes", type=int, default=200_000)
    parser.add_argument(
        "--token",
        default=os.environ.get("RERANKER_TOKEN", ""),
        help="Optional bearer token required for /score",
    )
    parser.add_argument("--fp16", dest="fp16", action="store_true", default=True)
    parser.add_argument("--no-fp16", dest="fp16", action="store_false")
    return parser.parse_args()


def resolve_path(value: str | Path) -> Path:
    path = Path(value).expanduser()
    if not path.is_absolute():
        path = ROOT / path
    return path.resolve()


def load_runtime(args: argparse.Namespace) -> Runtime:
    model_path = resolve_path(args.model)
    if not model_path.exists():
        raise FileNotFoundError(
            f"Model not found: {model_path}. Run `npm run ml:train` first."
        )

    device = select_device(args.device)
    fp16 = bool(args.fp16 and device.type == "cuda")
    print(f"device: {json.dumps(describe_device(device), sort_keys=True)}", flush=True)
    print(f"loading tokenizer: {model_path}", flush=True)
    tokenizer = AutoTokenizer.from_pretrained(model_path)
    print(f"loading model: {model_path}", flush=True)
    model = AutoModelForSequenceClassification.from_pretrained(model_path)
    model.to(device)
    model.eval()

    if device.type == "cuda":
        print(
            f"GPU memory after load: {torch.cuda.memory_allocated() / (1024**2):.0f} MiB",
            flush=True,
        )
    if args.fp16 and not fp16:
        print("fp16 disabled because the selected device is not CUDA.", flush=True)

    print("warming up", flush=True)
    score_texts(
        model,
        tokenizer,
        "Warm-up resume: backend engineer with Python and SQL.",
        "Warm-up posting: build reliable services and review code.",
        device,
        max_length=args.max_length,
        fp16=fp16,
    )

    return Runtime(
        model=model,
        tokenizer=tokenizer,
        device=device,
        model_name=model_path.name,
        max_length=args.max_length,
        max_chars=args.max_chars,
        max_body_bytes=args.max_body_bytes,
        token=args.token.strip(),
        fp16=fp16,
    )


def make_handler(runtime: Runtime) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        server_version = "PelagicReranker/1.0"

        def _send(self, status: HTTPStatus, payload: dict[str, Any]) -> None:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(body)

        def _authorized(self) -> bool:
            if not runtime.token:
                return True
            header = self.headers.get("Authorization", "")
            if header.startswith("Bearer "):
                supplied = header[7:].strip()
            else:
                supplied = self.headers.get("X-Reranker-Token", "").strip()
            return hmac.compare_digest(supplied, runtime.token)

        def do_GET(self) -> None:  # noqa: N802 - BaseHTTPRequestHandler API
            if self.path != "/health":
                self._send(HTTPStatus.NOT_FOUND, {"error": "not found"})
                return
            self._send(
                HTTPStatus.OK,
                {
                    "status": "ok",
                    "model": runtime.model_name,
                    "device": describe_device(runtime.device),
                    "max_chars": runtime.max_chars,
                    "boundary": BOUNDARY,
                },
            )

        def do_POST(self) -> None:  # noqa: N802 - BaseHTTPRequestHandler API
            if self.path != "/score":
                self._send(HTTPStatus.NOT_FOUND, {"error": "not found"})
                return
            if not self._authorized():
                self._send(HTTPStatus.UNAUTHORIZED, {"error": "unauthorized"})
                return

            try:
                length = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                length = 0
            if length <= 0:
                self._send(HTTPStatus.BAD_REQUEST, {"error": "a JSON body is required"})
                return
            if length > runtime.max_body_bytes:
                self._send(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, {"error": "request body too large"})
                return

            raw = self.rfile.read(length)
            try:
                payload = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                self._send(HTTPStatus.BAD_REQUEST, {"error": "invalid JSON"})
                return
            if not isinstance(payload, dict):
                self._send(HTTPStatus.BAD_REQUEST, {"error": "the body must be a JSON object"})
                return

            resume = payload.get("resume")
            job_text = payload.get("job_text")
            if not isinstance(resume, str) or not isinstance(job_text, str):
                self._send(
                    HTTPStatus.BAD_REQUEST,
                    {"error": "resume and job_text must both be strings"},
                )
                return
            if not resume.strip() or not job_text.strip():
                self._send(
                    HTTPStatus.BAD_REQUEST,
                    {"error": "resume and job_text must both be non-empty"},
                )
                return
            if len(resume) + len(job_text) > runtime.max_chars:
                self._send(
                    HTTPStatus.REQUEST_ENTITY_TOO_LARGE,
                    {
                        "error": "resume + job_text exceeds the configured limit",
                        "max_chars": runtime.max_chars,
                    },
                )
                return

            started = time.perf_counter()
            try:
                with runtime.lock:
                    score, verdict = score_texts(
                        runtime.model,
                        runtime.tokenizer,
                        resume,
                        job_text,
                        runtime.device,
                        max_length=runtime.max_length,
                        fp16=runtime.fp16,
                    )
            except Exception as exc:
                # Do not echo the exception: it can contain document fragments.
                print(f"scoring failed: {type(exc).__name__}", file=sys.stderr, flush=True)
                self._send(HTTPStatus.INTERNAL_SERVER_ERROR, {"error": "scoring failed"})
                return

            elapsed_ms = round((time.perf_counter() - started) * 1000.0, 1)
            self._send(
                HTTPStatus.OK,
                {
                    "score": round(score, 2),
                    "verdict": verdict,
                    "model": runtime.model_name,
                    "device": describe_device(runtime.device),
                    "elapsed_ms": elapsed_ms,
                    "boundary": BOUNDARY,
                },
            )

        def log_message(self, format: str, *args: Any) -> None:
            # BaseHTTPRequestHandler logs the request line only; no body is
            # available here, and no body is ever passed to the logger.
            super().log_message(format, *args)

    return Handler


def main() -> int:
    args = parse_args()
    runtime = load_runtime(args)
    server = ThreadingHTTPServer((args.host, args.port), make_handler(runtime))
    server.daemon_threads = True
    print(
        f"listening on http://{args.host}:{args.port} "
        f"(model={runtime.model_name}, max_chars={runtime.max_chars})",
        flush=True,
    )
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("stopping", flush=True)
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
