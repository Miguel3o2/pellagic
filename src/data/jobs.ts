import type { JobPosting } from '../types'

export const SAMPLE_RESUME = `Priya Raman
priya.raman@email.com  ·  San Francisco, CA  ·  github.com/priya-raman

Staff Machine Learning Engineer

SUMMARY
ML engineer with 9 years building production ranking, NLP, and LLM systems. I ship models past the notebook: feature stores, evaluation harnesses, latency budgets, and on-call.

EXPERIENCE
Staff ML Engineer, Northwind Markets — 2021–Present
• Owned search ranking for 42M weekly queries; lifted NDCG@10 by 6.4% with a two-tower retrieval + LightGBM rerank stack.
• Fine-tuned encoder and decoder LLMs (Llama 3, Mistral) for catalog QA; reduced agent handle time 18% with RAG over product docs.
• Built an evaluation suite: offline metrics, slice analysis, and online A/B tests with CUPED. Documented failure modes, not just lifts.
• Productionized models on AWS (SageMaker, ECS, S3) with Docker; p95 serving latency 47ms.

Senior ML Engineer, Helio Health — 2018–2021
• Clinical NLP on notes: named-entity extraction, section classification, and de-identification. Precision@90% recall was the contract.
• Spark + Python feature pipelines on 11TB of claims. SQL-heavy analytics with clinicians in the loop.
• Mentored 4 engineers; introduced model cards and data quality monitors.

ML Engineer, Vector Labs — 2015–2018
• Computer vision for warehouse SKU detection (PyTorch). Kalman tracking, hard-negative mining, weekly retrains.
• Experiment tracking, dataset versioning, and a thin FastAPI inference service.

SKILLS
Python, PyTorch, scikit-learn, LightGBM, Spark, SQL, AWS, Docker, RAG, LLMs, ranking, NLP, A/B testing, feature stores, MLOps
Education: M.S. Computer Science, Georgia Tech
`

export const JOBS: JobPosting[] = [
  {
    id: 'atlas-staff-ml',
    company: 'Atlas Search',
    title: 'Staff Machine Learning Engineer, Ranking',
    location: 'San Francisco · Hybrid',
    type: 'Full-time',
    seniority: 'Staff',
    domain: 'Search / marketplace',
    posted: '2d ago',
    salary: '$240k–$310k + equity',
    description: `Atlas Search is hiring a Staff Machine Learning Engineer to own retrieval and ranking for our jobs marketplace.

You will:
• Design two-tower retrieval and learning-to-rank models (LightGBM / neural rerankers) for candidate-job matching.
• Define offline metrics (NDCG, recall@k) and run online A/B tests with clear guardrails.
• Fine-tune embeddings and small LLMs for query understanding; production RAG is a plus.
• Partner with product on calibration: we do not want opaque “match scores.”
• Own latency, monitoring, and incident response for the ranking path on AWS.

Requirements:
• 7+ years in applied ML, including 3+ years in ranking, recsys, or search.
• Strong Python, SQL, and at least one of PyTorch or TensorFlow.
• Experience shipping models with Docker, feature stores, and Spark or equivalent.
• Evidence of statistical rigor: A/B testing, slice evaluation, calibration.
• Staff-level communication: you can defend a metric choice to a skeptical PM.

Nice to have: Kubernetes, GCP, MLflow, resume parsing, LLM evals.`,
  },
  {
    id: 'lumen-nlp',
    company: 'Lumen Clinical',
    title: 'Senior NLP Engineer',
    location: 'Remote · US',
    type: 'Full-time',
    seniority: 'Senior',
    domain: 'Healthcare',
    posted: '5d ago',
    salary: '$190k–$240k',
    description: `Lumen Clinical builds documentation tools for hospital systems. We need a Senior NLP Engineer who has shipped models against PHI.

Requirements:
• 5+ years NLP: NER, section classification, de-identification, or clinical language models.
• Python, spaCy or Hugging Face transformers, and production inference (FastAPI or similar).
• Comfort with HIPAA constraints, evaluation with clinicians, and precision/recall tradeoffs.
• SQL and Spark or dbt for large EHR extracts.
Nice to have: AWS, Docker, LLM fine-tuning, RAG over guidelines.`,
  },
  {
    id: 'forge-mlops',
    company: 'Forge Cloud',
    title: 'MLOps Engineer',
    location: 'Austin · On-site',
    type: 'Full-time',
    seniority: 'Mid-Senior',
    domain: 'Infrastructure',
    posted: '1w ago',
    salary: '$170k–$210k',
    description: `Forge Cloud is hiring an MLOps Engineer to industrialize training and serving.

You will own:
• CI/CD for models, feature stores, and canary deploys on Kubernetes.
• GPU cluster utilization, experiment tracking (MLflow / W&B), and model registry.
• Terraform, AWS or GCP, Docker, Prometheus/Grafana.

Requirements:
• 4+ years platform or ML infrastructure.
• Python and one of Go or TypeScript.
• Deep Kubernetes, not “I ran a notebook on a pod once.”
• Terraform, IAM, and cost controls.

This is not a research role. We need someone who likes on-call.`,
  },
  {
    id: 'north-applied',
    company: 'Northline',
    title: 'Applied Scientist, Recommendations',
    location: 'New York · Hybrid',
    type: 'Full-time',
    seniority: 'Senior',
    domain: 'Media / recsys',
    posted: '3d ago',
    salary: '$210k–$270k',
    description: `Northline is a streaming company. Applied Scientists here publish internally and ship weekly.

Requirements:
• PhD or equivalent industry experience in recsys, bandits, or causal inference.
• TensorFlow or PyTorch, large-scale data (Spark, BigQuery).
• Experience with sequential models, two-tower retrieval, and exploration policies.
• Ability to write a one-pager that a VP will actually read.

Nice to have: JAX, on-device ranking, ads ranking.`,
  },
  {
    id: 'harbor-ds',
    company: 'Harbor Bank',
    title: 'Lead Data Scientist, Credit Risk',
    location: 'Chicago · Hybrid',
    type: 'Full-time',
    seniority: 'Lead',
    domain: 'Fintech / risk',
    posted: '4d ago',
    salary: '$185k–$230k',
    description: `Harbor Bank needs a Lead Data Scientist for unsecured credit.

Requirements:
• 8+ years risk modeling: PD/LGD, scorecards, reject inference.
• Strong SQL, Python, and regulatory documentation (SR 11-7, model risk).
• Experience with XGBoost/LightGBM, monotonic constraints, and fairness slices.
• People leadership: you will manage 3 scientists.

MLOps and LLMs are not the job. Credit is.`,
  },
  {
    id: 'orbit-fullstack',
    company: 'Orbit Freight',
    title: 'Senior Full-Stack Engineer',
    location: 'Seattle · Hybrid',
    type: 'Full-time',
    seniority: 'Senior',
    domain: 'Logistics',
    posted: '6d ago',
    salary: '$165k–$200k',
    description: `Orbit Freight is rewriting dispatch tools.

Requirements:
• 5+ years TypeScript, React, and Node or Python backends.
• Postgres, Redis, and event-driven systems.
• Product sense: you have shipped operator-facing UIs, not just dashboards.
Nice to have: mapbox, Kafka, on-call experience.`,
  },
]

export function getJob(id: string | null | undefined) {
  if (!id) return JOBS[0]
  return JOBS.find((job) => job.id === id) ?? JOBS[0]
}
