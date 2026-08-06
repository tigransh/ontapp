#!/usr/bin/env python3
"""Initialize fresh domain NER/REL models from a base BERT checkpoint.

Creates models with no prior domain-specific fine-tuning (no chess knowledge).
Usage:
  python init_domain_models.py <ner_dir> <rel_dir> [ner_baseline_dir] [rel_baseline_dir] [base_model]
"""

import json
import os
import shutil
import sys


def _parse_labels(raw, defaults):
    if not raw or not str(raw).strip():
        return defaults
    labels = [part.strip() for part in str(raw).split(",") if part.strip()]
    return labels or defaults


def init_token_classification(output_dir, base_model, labels):
    from transformers import BertForTokenClassification, BertTokenizerFast

    id2label = {i: label for i, label in enumerate(labels)}
    label2id = {label: i for i, label in enumerate(labels)}
    model = BertForTokenClassification.from_pretrained(
        base_model,
        num_labels=len(labels),
        id2label=id2label,
        label2id=label2id,
        ignore_mismatched_sizes=True,
    )
    tokenizer = BertTokenizerFast.from_pretrained(base_model)

    os.makedirs(output_dir, exist_ok=True)
    model.save_pretrained(output_dir)
    tokenizer.save_pretrained(output_dir)

    meta = {
        "initialized_from": base_model,
        "task": "ner",
        "labels": labels,
        "domain_seed": False,
    }
    with open(os.path.join(output_dir, "domain_init.json"), "w", encoding="utf-8") as f:
        json.dump(meta, f, indent=2)


def init_sequence_classification(output_dir, base_model, labels):
    from transformers import BertForSequenceClassification, BertTokenizerFast

    id2label = {i: label for i, label in enumerate(labels)}
    label2id = {label: i for i, label in enumerate(labels)}
    model = BertForSequenceClassification.from_pretrained(
        base_model,
        num_labels=len(labels),
        id2label=id2label,
        label2id=label2id,
        ignore_mismatched_sizes=True,
        problem_type="single_label_classification",
    )
    tokenizer = BertTokenizerFast.from_pretrained(base_model)

    os.makedirs(output_dir, exist_ok=True)
    model.save_pretrained(output_dir)
    tokenizer.save_pretrained(output_dir)

    meta = {
        "initialized_from": base_model,
        "task": "rel",
        "labels": labels,
        "domain_seed": False,
    }
    with open(os.path.join(output_dir, "domain_init.json"), "w", encoding="utf-8") as f:
        json.dump(meta, f, indent=2)


def copy_as_baseline(source_dir, baseline_dir):
    if os.path.exists(baseline_dir):
        shutil.rmtree(baseline_dir)
    shutil.copytree(source_dir, baseline_dir)


def main():
    if len(sys.argv) < 3:
        print(
            "Usage: python init_domain_models.py <ner_dir> <rel_dir> "
            "[ner_baseline_dir] [rel_baseline_dir] [base_model]",
            file=sys.stderr,
        )
        return 1

    ner_dir = sys.argv[1]
    rel_dir = sys.argv[2]
    ner_baseline_dir = sys.argv[3] if len(sys.argv) > 3 and sys.argv[3] else None
    rel_baseline_dir = sys.argv[4] if len(sys.argv) > 4 and sys.argv[4] else None
    base_model = sys.argv[5] if len(sys.argv) > 5 and sys.argv[5] else os.environ.get(
        "LEMP_BASE_MODEL", "bert-base-uncased"
    )

    ner_labels = _parse_labels(
        os.environ.get("LEMP_NER_LABELS"),
        ["O", "B-Entity", "I-Entity"],
    )
    rel_labels = _parse_labels(
        os.environ.get("LEMP_REL_LABELS"),
        ["no_relation", "related"],
    )

    print(f"STATUS: Initializing fresh NER model from {base_model} -> {ner_dir}", flush=True)
    init_token_classification(ner_dir, base_model, ner_labels)
    print(f"STATUS: Initializing fresh REL model from {base_model} -> {rel_dir}", flush=True)
    init_sequence_classification(rel_dir, base_model, rel_labels)

    if ner_baseline_dir:
        print(f"STATUS: Saving NER baseline snapshot -> {ner_baseline_dir}", flush=True)
        copy_as_baseline(ner_dir, ner_baseline_dir)
    if rel_baseline_dir:
        print(f"STATUS: Saving REL baseline snapshot -> {rel_baseline_dir}", flush=True)
        copy_as_baseline(rel_dir, rel_baseline_dir)

    print("STATUS: Domain models initialized without prior domain knowledge", flush=True)
    print(json.dumps({
        "success": True,
        "base_model": base_model,
        "ner_dir": os.path.abspath(ner_dir),
        "rel_dir": os.path.abspath(rel_dir),
        "ner_labels": ner_labels,
        "rel_labels": rel_labels,
    }))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
