package com.jobagentic.util;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SkillsConstants {
    public static final List<SkillDefinition> SKILLS = Arrays.asList(
        new SkillDefinition("python", new String[]{"python3"}, "stack"),
        new SkillDefinition("pytorch", new String[]{"torch"}, "stack"),
        new SkillDefinition("tensorflow", new String[]{"tf ", "keras"}, "stack"),
        new SkillDefinition("scikit-learn", new String[]{"sklearn", "scikit learn"}, "stack"),
        new SkillDefinition("lightgbm", new String[]{"lgbm", "gbdt"}, "stack"),
        new SkillDefinition("xgboost", new String[]{"xgb"}, "stack"),
        new SkillDefinition("spark", new String[]{"pyspark", "apache spark"}, "stack"),
        new SkillDefinition("sql", new String[]{"postgres", "bigquery"}, "stack"),
        new SkillDefinition("aws", new String[]{"sagemaker", "s3", "ecs", "amazon web services"}, "stack"),
        new SkillDefinition("gcp", new String[]{"google cloud", "vertex", "bigquery"}, "stack"),
        new SkillDefinition("docker", new String[]{"containers", "containerized"}, "stack"),
        new SkillDefinition("kubernetes", new String[]{"k8s"}, "stack"),
        new SkillDefinition("fastapi", new String[]{"flask", "inference service"}, "stack"),
        new SkillDefinition("mlflow", new String[]{"experiment tracking", "w&b", "wandb"}, "stack"),
        new SkillDefinition("terraform", new String[]{"iac", "infrastructure as code"}, "stack"),
        new SkillDefinition("ranking", new String[]{"learning-to-rank", "ltr", "ndcg", "rerank"}, "skills"),
        new SkillDefinition("retrieval", new String[]{"two-tower", "two tower", "recsys", "recommender"}, "skills"),
        new SkillDefinition("nlp", new String[]{"named-entity", "ner", "transformers", "spacy"}, "skills"),
        new SkillDefinition("llm", new String[]{"llms", "llama", "mistral", "language model"}, "skills"),
        new SkillDefinition("rag", new String[]{"retrieval-augmented", "retrieval augmented"}, "skills"),
        new SkillDefinition("a/b testing", new String[]{"ab test", "online experiment", "cuped"}, "method"),
        new SkillDefinition("feature stores", new String[]{"feature store", "feature pipeline"}, "skills"),
        new SkillDefinition("mlops", new String[]{"model registry", "model monitoring"}, "skills"),
        new SkillDefinition("computer vision", new String[]{"cv ", "object detection", "warehouse sku"}, "skills"),
        new SkillDefinition("calibration", new String[]{"calibrated", "opaque match"}, "method"),
        new SkillDefinition("embeddings", new String[]{"encoder", "vector"}, "skills"),
        new SkillDefinition("hipaa", new String[]{"phi", "clinical", "ehr"}, "domain"),
        new SkillDefinition("credit risk", new String[]{"pd/lgd", "scorecard", "sr 11-7"}, "domain"),
        new SkillDefinition("search", new String[]{"query understanding", "marketplace"}, "domain"),
        new SkillDefinition("typescript", new String[]{"react", "node"}, "stack"),
        new SkillDefinition("go", new String[]{"golang"}, "stack")
    );

    /**
     * Insertion-ordered, not a plain HashMap. The TypeScript scorer walks the
     * same table and picks the longest match, so order no longer decides the
     * answer — but keeping the two tables in the same order makes that easy to
     * see, and makes any future tie-break stable across JVM runs.
     */
    public static final Map<String, Integer> SENIORITY_RANK = new LinkedHashMap<>();
    static {
        SENIORITY_RANK.put("intern", 0);
        SENIORITY_RANK.put("junior", 1);
        SENIORITY_RANK.put("mid-senior", 2);
        SENIORITY_RANK.put("mid", 2);
        SENIORITY_RANK.put("senior", 3);
        SENIORITY_RANK.put("lead", 4);
        SENIORITY_RANK.put("staff", 4);
        SENIORITY_RANK.put("principal", 5);
        SENIORITY_RANK.put("director", 5);
    }

    public static final Map<String, String[]> FAMILY_HITS = new LinkedHashMap<>();
    static {
        FAMILY_HITS.put("pytorch", new String[]{"tensorflow", "keras"});
        FAMILY_HITS.put("tensorflow", new String[]{"pytorch"});
        FAMILY_HITS.put("aws", new String[]{"gcp", "azure"});
        FAMILY_HITS.put("gcp", new String[]{"aws"});
        FAMILY_HITS.put("lightgbm", new String[]{"xgboost"});
        FAMILY_HITS.put("xgboost", new String[]{"lightgbm"});
    }
}
