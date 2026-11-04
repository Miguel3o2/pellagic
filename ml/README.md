# Reranker harness and optional sidecar

This directory contains an **offline experiment** and an **optional local
sidecar**. The product scores every resume with the deterministic TypeScript and
Java scorers. The sidecar is off by default; when the backend is explicitly
configured to use it, it adds an advisory second opinion and never changes the
report's `overall` or `verdict`. Nothing in `ml/` is imported by the API,
frontend, or extension.

The harness exists to answer one narrow question: can a small cross-encoder
learn to agree with the deterministic scorer on held-out, synthetic
resume/posting pairs? The scorer is the teacher, the label, and the guard. The
model is a distillation baseline, not a replacement.

## Why this shape

- **No customer data.** `generate_dataset.mjs` builds fictional resumes and
  postings from templates. It reads no account, tracker, report, or uploaded
  resume.
- **One scorer.** Labels come from `src/lib/evaluate.ts`, loaded through Vite SSR
  exactly as `tools/generate-scoring-golden.mjs` does. There is no Python copy of
  the scoring rules to drift.
- **A reranker, not a writer.** The model predicts a fit score. It does not
  generate resume text, so it cannot invent experience. The existing resume
  editor guard is untouched.
- **Held-out by job.** Every variant of a job lands in one split, so a test
  resume is never a sibling of a training resume for the same posting.

## Hardware

The default configuration targets a 6 GB GTX 1660 Ti (Turing, compute capability
7.5):

| Setting | Default |
| --- | --- |
| Base model | `cross-encoder/ms-marco-MiniLM-L-6-v2` (~22M params) |
| Precision | fp16 (Turing has no useful bf16 path) |
| Batch size | 8 |
| Gradient accumulation | 4 |
| Effective batch | 32 |
| Max sequence length | 512 |
| Epochs | 3 |

That should fit in 6 GB with room for activations. If it does not, lower
`--batch-size` to 4 and raise `--grad-accum` to 8; the effective batch stays the
same. Lower `--max-length` to 384 only if you also accept that the tail of a
long posting may be truncated.

The base checkpoint's head is for MS MARCO binary relevance, not a 0-100 fit
score. The trainer reinitializes that head as a linear regression, sets its bias
to the mean normalized label, and gives the head a 5x learning rate while the
encoder starts at 2e-5. The inference path clamps the raw output to 0-1 and
multiplies by 100; there is no sigmoid to saturate. Without that, the pretrained
head can sit near 0 and the first epoch spends its time climbing out of
saturation.

## Setup

Python 3.11 is required. Python 3.15 is the system default on the development
machine and has no PyTorch wheels; the 3.12 install is broken. The setup script
uses `py -3.11`.

```powershell
npm run ml:generate   # writes ml/data/synthetic.jsonl (ignored by git)
npm run ml:setup      # creates .venv-ml and installs CUDA PyTorch + deps
npm run ml:smoke      # one short GPU epoch, output in ml/runs/smoke-reranker
npm run ml:train      # full run, output in ml/models/pelagic-reranker
npm run ml:serve      # optional HTTP sidecar on 127.0.0.1:8090
```

`ml:setup` installs the CUDA 12.8 wheel by default. If your driver needs a
different wheel, pass the index to the script:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File ml/setup.ps1 `
  -TorchIndexUrl https://download.pytorch.org/whl/cu126
```

Check the GPU independently:

```powershell
.\.venv-ml\Scripts\python.exe -c "import torch; print(torch.__version__, torch.cuda.is_available(), torch.cuda.get_device_name(0))"
```

## Dataset

`ml/data/synthetic.jsonl` is generated and ignored. The default is 200 job
groups x 10 resume variants = 2,000 rows, split 80/10/10 by job group. Each row
contains the resume text, the posting text, the scorer's `overall` label, the
verdict, axis scores, and per-skill matched/missing status.

With the default 512-token limit, the generated pairs average 408 tokens
(p50 404, p99 494, max 517); only four rows lose a few trailing tokens. A
256-token limit would truncate every row, which is why 512 is the default.

The generator deliberately includes collision-shaped distractors: `storage`,
`research`, `algorithm`, `partner`, `philosophy`, `reactive`, `specs`, and
`average`. Those are not RAG, search, Go, NER, HIPAA, React, ECS, or RAG. The
scorer's whole-term boundary is what keeps them out, and the model should learn
the same distinction rather than a substring shortcut.

See [`DATASET.md`](DATASET.md) for the dataset card and limitations.

## What training writes

Under `ml/models/pelagic-reranker/` (or `ml/runs/smoke-reranker/` for smoke):

- `config.json`, `model.safetensors`, tokenizer files - the checkpoint
- `training_config.json` - model, seed, batch, precision, device, splits
- `history.json` - train loss and validation metrics per epoch
- `metrics.json` - best validation metrics and held-out test metrics
- `test_predictions.jsonl` - per-row prediction, label, error, and verdict

The metrics are agreement with the deterministic scorer, not hiring quality.
MAE, RMSE, Pearson, Spearman, within-5/within-10, and verdict accuracy are
reported. A high number means the model learned the synthetic teacher's
behavior; it does not mean the teacher is right.

## Results

A full 3-epoch run completed on the GTX 1660 Ti (CUDA 12.8, PyTorch
`2.11.0+cu128`, fp16) in about 7.4 minutes. The best checkpoint was epoch 3.

| Split | n | MAE | RMSE | Pearson | Spearman | within 5 | within 10 | verdict accuracy |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Validation, best epoch | 200 | 5.438 | 6.600 | 0.775 | 0.791 | 0.480 | 0.895 | 0.590 |
| Test, held out | 200 | 6.597 | 8.326 | 0.739 | 0.746 | 0.460 | 0.790 | 0.535 |

The test labels average 68.50 and the predictions average 70.88, so the model
over-predicts slightly. Train loss fell from 0.0278 to 0.0112 to 0.0073 across
the three epochs. These numbers are agreement with the deterministic scorer on
unseen synthetic job groups, not hiring quality. The verdict bucket is the
weakest result: at 53.5% it is not good enough to drive a production decision or
to replace the scorer. The checkpoint is not part of the default deployment; the
optional sidecar below exposes it as an advisory signal only.

## Evaluate and predict

```powershell
npm run ml:evaluate
.\.venv-ml\Scripts\python.exe ml/evaluate.py --split val
.\.venv-ml\Scripts\python.exe ml/predict.py --json ml/data/synthetic.jsonl --json-index 0
```

`predict.py` also accepts `--resume` and `--job` text files, or `--resume-text`
and `--job-text`. It prints one score and verdict, with a boundary note.

## Online sidecar (opt-in)

`serve.py` is a standard-library HTTP server around the same checkpoint. It
keeps the model in memory and is safe to leave running while the backend scores
reports. It binds to loopback by default.

```powershell
npm run ml:serve
# or, with an explicit device and token:
npm run ml:serve -- --device cuda --token shared-secret
```

Endpoints:

| Method | Path | Body / result |
| --- | --- | --- |
| `GET` | `/health` | model name, device, configured limits, boundary note |
| `POST` | `/score` | `{"resume": "...", "job_text": "..."}` → `{score, verdict, model, device, elapsed_ms, boundary}` |

The server rejects an empty body, non-string fields, a missing `resume` or
`job_text`, a body over `--max-body-bytes`, and a pair over `--max-chars`
(default 40,000 characters). It serializes inference behind a lock, uses fp16
when the selected device is CUDA, and returns a generic error without echoing
document text. `--token` adds a bearer check; use it whenever the sidecar is
reachable by anything other than the backend process.

The backend side is feature-flagged and fail-open:

```powershell
$env:RERANKER_ENABLED='true'
$env:RERANKER_URL='http://127.0.0.1:8090'
$env:RERANKER_TOKEN='shared-secret'   # if the sidecar uses one
$env:RERANKER_TIMEOUT_MS='3000'
$env:RERANKER_MAX_CHARS='40000'
```

When enabled, `/api/evaluate` and `/api/evaluate/file` attach an optional
`reranker` object to the report. The report page shows it as **Model second
opinion · experimental**. The deterministic `overall` and `verdict` are never
changed. If the sidecar is disabled, unavailable, times out, returns a malformed
body, or the pair is too large, the object is omitted and the deterministic
report is returned unchanged.

The sidecar does not log or persist request bodies, does not train on requests,
and is not included in the default single-image Docker deployment. Run it on the
host (or a private sidecar) and point `RERANKER_URL` at it. Do not put it on a
public port without a token and a network boundary.

## Container (optional)

The sidecar has its own image and is not part of the single app image. The app
image still serves the site and API from one origin; the model is an optional
separate service.

CPU:

```powershell
# checkpoint must exist at ml/models/pelagic-reranker
$env:RERANKER_TOKEN='shared-secret'   # optional but recommended
docker compose --profile reranker up -d --build reranker
```

GPU (GTX 1660 Ti):

```powershell
$env:RERANKER_TOKEN='shared-secret'
docker compose -f docker-compose.yml -f docker-compose.reranker-gpu.yml --profile reranker up -d --build reranker
```

The GPU override uses `pytorch/pytorch:2.7.1-cuda12.8-cudnn9-runtime` and needs
Docker Desktop with GPU support, or Linux with the NVIDIA Container Toolkit. It
sets `RERANKER_DEVICE=cuda`; the CPU image leaves it on `auto`, which resolves to
CPU when no CUDA device is visible.

The checkpoint is mounted read-only from `ml/models/pelagic-reranker`; it is not
baked into the image. Set `RERANKER_PORT` to publish a different host port (the
container still listens on 8090). The service is published on `127.0.0.1` by
default. `RERANKER_TOKEN` is read by both the sidecar and the app. For a real
deployment, inject that token from your secret store rather than leaving it in a
shell history or a compose file.

To run the app and the sidecar together:

```powershell
$env:RERANKER_ENABLED='true'
$env:RERANKER_TOKEN='shared-secret'
docker compose --profile full --profile reranker up -d --build
```

The app reaches the sidecar at `http://reranker:8090` by service name. If you
run the sidecar on the host instead, set `RERANKER_URL` to
`http://host.docker.internal:8090` (Docker Desktop) and enable it explicitly.

## Keyword evidence (consented corpus)

The product also has a separate, opt-in corpus for keyword effectiveness. It is
not the reranker and does not train this checkpoint. When the backend is
configured with `TRAINING_CORPUS_ENABLED=true` and a valid
`TRAINING_CORPUS_KEY`, a submission is stored only if the user ticks consent.
The raw resume is AES-GCM encrypted; the analysis reads separate
de-identified `keyword-observations-YYYY-MM/*.jsonl` files that contain no
resume text. AI suggestion feedback lives in its own
`suggestion-feedback-YYYY-MM/*.jsonl` stream and is deliberately not read by
this analysis: an accepted or rejected suggestion is not a measured score lift.
`npm run feedback:summary` reports those decisions per term and tier for an
operator, and nothing in `ml/` consumes its output either.

Analyse it without decrypting anything:

```powershell
npm run ml:keywords
```

The script writes `ml/models/keyword-effectiveness.json` (ignored by git) with
per-term sample counts, matched/missing averages, lift, the same effective flag
the Java gate uses, and a small logistic-regression baseline over keyword
presence. The production AI gate remains the deterministic Java check; the
baseline is an offline comparison, not an automatic replacement.

## What this does not do

- This reranker does not train on customer resumes. The separate keyword
  pipeline above does, but only from explicitly consented, de-identified
  observations; it never feeds this reranker.
- It does not replace `src/lib/evaluate.ts` or `EvaluationService.java`. The
  optional sidecar is advisory; `overall` and `verdict` remain deterministic.
- It does not generate resume edits or add skills. The deterministic editor and
  `ResumeEditGuard` remain the only path that touches a resume.
- It does not feed inference requests back into training. The checkpoint is
  trained only on the synthetic dataset.
- It is not part of the default Docker image. A production ranking use would
  still need human-reviewed pairs, calibration, and a way to keep the
  deterministic score visible as the guard.

## Troubleshooting

- **`torch.cuda.is_available()` is false** - the installed wheel is CPU-only, or
  the NVIDIA driver is too old. Re-run `ml/setup.ps1`, then check
  `nvidia-smi`.
- **CUDA out of memory** - lower `--batch-size` to 4, raise `--grad-accum` to 8,
  or lower `--max-length` to 384. Do not use bf16 on this card.
- **Model download fails** - Hugging Face is unreachable from this machine.
  Download the checkpoint on another machine and pass a local path to
  `--model`.
- **`No module named transformers`** - the venv is missing; run
  `npm run ml:setup`, and use `.venv-ml\Scripts\python.exe`, not the system
  Python.
