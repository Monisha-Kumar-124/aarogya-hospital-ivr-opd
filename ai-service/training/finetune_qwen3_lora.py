#!/usr/bin/env python3
"""
GPU-Ready QLoRA Fine-Tuning Script for Qwen/Qwen3-4B on the Synthetic Hospital
IVR Conversation Dataset (datasets/ivr_conversations/{train,val}.jsonl).

HARDWARE REQUIREMENT:
- Requires an NVIDIA GPU with >= 12 GB VRAM (e.g., T4 16GB, L4 24GB, RTX 3090/4090).
- NOT executed on the CPU-only deployment VM.
- Install extra training deps on your GPU machine:
    pip install transformers>=4.51.0 peft>=0.14.0 trl>=0.13.0 bitsandbytes>=0.45.0 accelerate datasets
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path


def format_example(row: dict) -> str:
    target = json.dumps({
        "intent": row["expected_intent"],
        "action": row["expected_action"],
        "language": row["language"],
        "next_stage": row["stage"],
        "slots": row["expected_slots"],
        "reply": row["assistant_response"],
    }, ensure_ascii=False)
    return (
        "<|im_start|>system\n"
        "You are the multilingual AI IVR assistant for Aarogya Multi-Specialty Hospital. "
        "Output strict JSON only. Never invent token numbers or give medical diagnoses.<|im_end|>\n"
        f"<|im_start|>user\nStage={row['stage']} | Language={row['language']} | {row['user_utterance']}<|im_end|>\n"
        f"<|im_start|>assistant\n{target}<|im_end|>"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description="QLoRA fine-tuning for Qwen3-4B hospital IVR")
    parser.add_argument("--base-model", default="Qwen/Qwen3-4B")
    parser.add_argument("--train-file", default="/datasets/ivr_conversations/train.jsonl")
    parser.add_argument("--val-file", default="/datasets/ivr_conversations/val.jsonl")
    parser.add_argument("--output-dir", default="/models/adapters/qwen3-4b-hospital-ivr-lora")
    parser.add_argument("--epochs", type=int, default=3)
    parser.add_argument("--lr", type=float, default=2e-4)
    parser.add_argument("--batch-size", type=int, default=4)
    parser.add_argument("--dry-run", action="store_true", help="Validate dataset formatting without loading GPU model")
    args = parser.parse_args()

    train_rows = [json.loads(l) for l in Path(args.train_file).read_text(encoding="utf-8").splitlines() if l.strip()]
    val_rows = [json.loads(l) for l in Path(args.val_file).read_text(encoding="utf-8").splitlines() if l.strip()]
    print(f"Loaded {len(train_rows)} train and {len(val_rows)} validation examples.")

    if args.dry_run:
        print("--- SAMPLE FORMATTED EXAMPLE ---")
        print(format_example(train_rows[0]))
        return

    import torch
    from datasets import Dataset
    from peft import LoraConfig, get_peft_model, prepare_model_for_kbit_training
    from transformers import AutoModelForCausalLM, AutoTokenizer, BitsAndBytesConfig, TrainingArguments
    from trl import SFTTrainer

    if not torch.cuda.is_available():
        raise RuntimeError("CUDA GPU required for QLoRA fine-tuning. Run with --dry-run on CPU hosts.")

    bnb_cfg = BitsAndBytesConfig(
        load_in_4bit=True,
        bnb_4bit_quant_type="nf4",
        bnb_4bit_compute_dtype=torch.bfloat16,
        bnb_4bit_use_double_quant=True,
    )
    tokenizer = AutoTokenizer.from_pretrained(args.base_model, trust_remote_code=True)
    tokenizer.pad_token = tokenizer.eos_token

    model = AutoModelForCausalLM.from_pretrained(
        args.base_model, quantization_config=bnb_cfg, device_map="auto", trust_remote_code=True
    )
    model = prepare_model_for_kbit_training(model)

    lora_cfg = LoraConfig(
        r=16,
        lora_alpha=32,
        lora_dropout=0.05,
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
        task_type="CAUSAL_LM",
    )
    model = get_peft_model(model, lora_cfg)

    train_ds = Dataset.from_list([{"text": format_example(r)} for r in train_rows])
    val_ds = Dataset.from_list([{"text": format_example(r)} for r in val_rows])

    targs = TrainingArguments(
        output_dir=args.output_dir,
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        gradient_accumulation_steps=4,
        learning_rate=args.lr,
        bf16=True,
        logging_steps=10,
        eval_strategy="epoch",
        save_strategy="epoch",
        report_to="none",
    )
    trainer = SFTTrainer(
        model=model,
        train_dataset=train_ds,
        eval_dataset=val_ds,
        dataset_text_field="text",
        max_seq_length=1024,
        tokenizer=tokenizer,
        args=targs,
    )
    trainer.train()
    model.save_pretrained(args.output_dir)
    tokenizer.save_pretrained(args.output_dir)
    print(f"Saved LoRA adapter to {args.output_dir}")


if __name__ == "__main__":
    main()
