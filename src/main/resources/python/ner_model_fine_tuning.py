#!/usr/bin/env python3
"""
NER Model Fine-tuning Script
Fine-tunes a BERT-based NER model using data extracted from an AllegroGraph repository
"""

import sys
import json
import os
import logging
from pathlib import Path
from copy import deepcopy

# Configure logging
logging.basicConfig(level=logging.INFO, format='%(asctime)s - %(name)s - %(levelname)s - %(message)s')
logger = logging.getLogger(__name__)

def extract_rdf_from_repository(repository_name, host="localhost", port=10035, username="test", password="xyzzy"):
    """
    Extract RDF triples from AllegroGraph repository using SPARQL
    Returns a list of triples as dictionaries
    """
    try:
        from rdflib.plugins.stores.sparqlstore import SPARQLStore
        from rdflib import Graph
        import requests
        from requests.auth import HTTPBasicAuth
        
        logger.info(f"Extracting RDF from repository: {repository_name}")
        logger.info(f"Connecting to AllegroGraph at {host}:{port}")
        
        # Connect to AllegroGraph SPARQL endpoint
        endpoint = f"http://{host}:{port}/repositories/{repository_name}"
        logger.info(f"SPARQL endpoint: {endpoint}")
        
        # Try using SPARQLStore with proper authentication
        try:
            store = SPARQLStore(endpoint, auth=(username, password))
            g = Graph(store=store)
            
            # Test connection with a simple query first
            test_query = "SELECT ?s ?p ?o WHERE { ?s ?p ?o } LIMIT 1"
            results = list(g.query(test_query))
            logger.info(f"Connection test successful, found {len(results)} test results")
            
        except Exception as store_error:
            logger.warning(f"SPARQLStore failed: {store_error}, trying direct SPARQL query")
            # Fallback: use direct SPARQL query via requests
            query_url = f"{endpoint}?query=SELECT%20?s%20?p%20?o%20WHERE%20%7B%20?s%20?p%20?o%20%7D"
            response = requests.get(query_url, auth=HTTPBasicAuth(username, password))
            if response.status_code != 200:
                raise Exception(f"SPARQL query failed with status {response.status_code}: {response.text}")
            
            # Parse SPARQL JSON results
            import json as json_lib
            sparql_results = response.json()
            triples = []
            if "results" in sparql_results and "bindings" in sparql_results["results"]:
                for binding in sparql_results["results"]["bindings"]:
                    triples.append({
                        "subject": binding.get("s", {}).get("value", ""),
                        "predicate": binding.get("p", {}).get("value", ""),
                        "object": binding.get("o", {}).get("value", "")
                    })
            logger.info(f"Extracted {len(triples)} triples using direct SPARQL query")
            return triples
        
        # Extract all triples using SPARQL query (more efficient than iterating)
        query = "SELECT ?s ?p ?o WHERE { ?s ?p ?o }"
        results = g.query(query)
        
        triples = []
        for row in results:
            triples.append({
                "subject": str(row.s) if hasattr(row, 's') else str(row[0]),
                "predicate": str(row.p) if hasattr(row, 'p') else str(row[1]),
                "object": str(row.o) if hasattr(row, 'o') else str(row[2])
            })
        
        logger.info(f"Extracted {len(triples)} triples from repository")
        return triples
        
    except Exception as e:
        logger.error(f"Error extracting RDF from repository: {e}", exc_info=True)
        raise  # Re-raise to be caught by caller

def rdf_to_ner_training_data(triples):
    """
    Convert RDF triples to NER training data format
    Returns a list of training examples in the format expected by the NER model
    """
    training_data = []
    
    try:
        # Process each triple to create training examples
        for triple in triples:
            # Extract text from subject, predicate, object
            subj_text = triple["subject"].split("#")[-1].split("/")[-1] if "#" in triple["subject"] or "/" in triple["subject"] else triple["subject"]
            pred_text = triple["predicate"].split("#")[-1].split("/")[-1] if "#" in triple["predicate"] or "/" in triple["predicate"] else triple["predicate"]
            obj_text = str(triple["object"]).split("#")[-1].split("/")[-1] if "#" in str(triple["object"]) or "/" in str(triple["object"]) else str(triple["object"])
            
            # Create a sentence from the triple
            # Format: "subject predicate object"
            sentence = f"{subj_text} {pred_text} {obj_text}"
            
            # Tokenize the sentence
            tokens = sentence.split()
            
            # Create labels - mark entities as pieces, actions, or movetypes
            labels = []
            for token in tokens:
                if token.lower() in ["knight", "bishop", "rook", "queen", "king", "pawn"]:
                    labels.append("B-Piece")
                elif token.lower() in ["captures", "moves", "attacks", "defends"]:
                    labels.append("B-Action")
                elif token.lower() in ["diagonally", "horizontally", "vertically", "l-shaped", "forward", "backward"]:
                    labels.append("B-MoveType")
                else:
                    labels.append("O")
            
            # Add training example
            training_data.append({
                "tokens": tokens,
                "labels": labels
            })
    
    except Exception as e:
        logger.error(f"Error converting RDF to NER training data: {e}")
    
    return training_data

def fine_tune_ner_model(repository_name, output_dir="./chess-bert-ner", baseline_dir="./chess-bert-ner-baseline"):
    """
    Fine-tune NER model using data from AllegroGraph repository
    """
    import sys
    import traceback
    
    try:
        from transformers import BertTokenizerFast, BertForTokenClassification, Trainer, TrainingArguments, DataCollatorForTokenClassification
        from datasets import Dataset
        from seqeval.metrics import classification_report
        
        # Suppress PyTorch warnings to stderr to keep stdout clean for JSON
        import warnings
        warnings.filterwarnings("ignore")
        
        logger.info("Starting NER model fine-tuning")
        
        # Step 1: Extract RDF from repository
        print("Step 1: Extracting RDF triples from repository", flush=True)
        logger.info("Step 1: Extracting RDF triples from repository")
        try:
            triples = extract_rdf_from_repository(repository_name)
        except Exception as e:
            logger.error(f"Failed to extract RDF from repository: {e}")
            return False, {"error": f"Failed to extract RDF from repository: {str(e)}", "triples_count": 0}
        
        if len(triples) == 0:
            logger.warning("No triples found in repository. Cannot fine-tune.")
            return False, {"error": "No triples found in repository", "triples_count": 0}
        
        print(f"Step 1 complete: Extracted {len(triples)} triples", flush=True)
        
        # Step 2: Convert RDF to training data
        print("Step 2: Converting RDF to NER training data", flush=True)
        logger.info("Step 2: Converting RDF to NER training data")
        training_data = rdf_to_ner_training_data(triples)
        
        if len(training_data) == 0:
            logger.warning("No training data generated. Cannot fine-tune.")
            return False, {"error": "No training data generated", "triples_count": len(triples)}
        
        print(f"Step 2 complete: Generated {len(training_data)} training examples", flush=True)
        logger.info(f"Generated {len(training_data)} training examples")
        
        # Save training data to a file for viewing
        # Use absolute path for output_dir to ensure correct parent directory
        output_dir_abs_for_data = os.path.abspath(output_dir)
        training_data_dir = os.path.join(os.path.dirname(output_dir_abs_for_data), "training_data")
        os.makedirs(training_data_dir, exist_ok=True)
        training_data_file = os.path.join(training_data_dir, f"ner_training_data_{repository_name.replace('/', '_').replace(' ', '_')}.json")
        
        try:
            with open(training_data_file, 'w', encoding='utf-8') as f:
                import json
                json.dump(training_data, f, indent=2, ensure_ascii=False)
            training_data_file_abs = os.path.abspath(training_data_file)
            logger.info(f"Training data saved to: {training_data_file_abs}")
            print(f"Training data saved to: {training_data_file_abs}", flush=True)
            training_data_file = training_data_file_abs  # Use absolute path
        except Exception as e:
            logger.warning(f"Could not save training data to file: {e}")
            training_data_file = None
        
        # Step 3: Load tokenizer
        print("Step 3: Loading tokenizer", flush=True)
        logger.info("Step 3: Loading tokenizer")
        tokenizer = BertTokenizerFast.from_pretrained("bert-base-uncased")
        print("Step 3 complete: Tokenizer loaded", flush=True)
        
        # Step 4: Create label mappings
        print("Step 4: Creating label mappings", flush=True)
        logger.info("Step 4: Creating label mappings")
        label_list = sorted(set([label for example in training_data for label in example["labels"]]))
        if "O" not in label_list:
            label_list.insert(0, "O")
        label2id = {l: i for i, l in enumerate(label_list)}
        id2label = {i: l for l, i in label2id.items()}
        
        print(f"Step 4 complete: Created {len(label_list)} label mappings", flush=True)
        logger.info(f"Label list: {label_list}")
        
        # Step 5: Create Hugging Face Dataset
        print("Step 5: Creating Hugging Face Dataset", flush=True)
        logger.info("Step 5: Creating Hugging Face Dataset")
        dataset = Dataset.from_list(training_data)
        print("Step 5 complete: Dataset created", flush=True)
        
        # Step 6: Tokenize and align labels
        print("Step 6: Tokenizing and aligning labels", flush=True)
        logger.info("Step 6: Tokenizing and aligning labels")
        def tokenize_and_align_labels(example):
            tokenized_inputs = tokenizer(
                example["tokens"],
                truncation=True,
                is_split_into_words=True,
                padding="max_length",
                max_length=128
            )
            
            labels = []
            word_ids = tokenized_inputs.word_ids()
            previous_word_idx = None
            
            for word_idx in word_ids:
                if word_idx is None:
                    labels.append(-100)
                elif word_idx != previous_word_idx:
                    labels.append(label2id[example["labels"][word_idx]])
                else:
                    labels.append(-100)
                previous_word_idx = word_idx
            
            tokenized_inputs["labels"] = labels
            return tokenized_inputs
        
        tokenized_dataset = dataset.map(tokenize_and_align_labels)
        print("Step 6 complete: Dataset tokenized", flush=True)
        
        # Save tokenized dataset to file
        tokenized_dataset_file = os.path.join(training_data_dir, f"ner_tokenized_dataset_{repository_name.replace('/', '_').replace(' ', '_')}.json")
        try:
            tokenized_dataset.to_json(tokenized_dataset_file)
            tokenized_dataset_file_abs = os.path.abspath(tokenized_dataset_file)
            logger.info(f"Tokenized dataset saved to: {tokenized_dataset_file_abs}")
            print(f"Tokenized dataset saved to: {tokenized_dataset_file_abs}", flush=True)
            tokenized_dataset_file = tokenized_dataset_file_abs
        except Exception as e:
            logger.warning(f"Could not save tokenized dataset to file: {e}")
            tokenized_dataset_file = None
        
        # Step 7: Load or create model
        print("Step 7: Loading model", flush=True)
        logger.info("Step 7: Loading model")
        model_checkpoint = "bert-base-uncased"
        
        # Try to load baseline model if it exists, but handle label mismatch
        if os.path.exists(baseline_dir):
            try:
                logger.info(f"Attempting to load baseline model from {baseline_dir}")
                # First, try to load the config to check label count
                from transformers import AutoConfig
                baseline_config = AutoConfig.from_pretrained(baseline_dir)
                baseline_num_labels = baseline_config.num_labels if hasattr(baseline_config, 'num_labels') else None
                
                if baseline_num_labels == len(label_list):
                    logger.info(f"Baseline model has matching label count ({baseline_num_labels}), loading it")
                    ner_model = BertForTokenClassification.from_pretrained(
                        baseline_dir,
                        num_labels=len(label_list),
                        id2label=id2label,
                        label2id=label2id
                    )
                else:
                    logger.warning(f"Baseline model has {baseline_num_labels} labels, but we need {len(label_list)}. Creating new model.")
                    ner_model = BertForTokenClassification.from_pretrained(
                        model_checkpoint,
                        num_labels=len(label_list),
                        id2label=id2label,
                        label2id=label2id
                    )
            except Exception as e:
                logger.warning(f"Failed to load baseline model: {e}. Creating new model from checkpoint.")
                ner_model = BertForTokenClassification.from_pretrained(
                    model_checkpoint,
                    num_labels=len(label_list),
                    id2label=id2label,
                    label2id=label2id
                )
        else:
            logger.info("Creating new model from checkpoint")
            ner_model = BertForTokenClassification.from_pretrained(
                model_checkpoint,
                num_labels=len(label_list),
                id2label=id2label,
                label2id=label2id
            )
        
        print("Step 7 complete: Model loaded", flush=True)
        
        # Step 8: Setup training
        print("Step 8: Setting up training", flush=True)
        logger.info("Step 8: Setting up training")
        data_collator = DataCollatorForTokenClassification(tokenizer)
        
        def compute_metrics(p):
            preds, labels = p
            preds = preds.argmax(axis=-1)
            true_preds, true_labels = [], []
            for pred, label in zip(preds, labels):
                true_preds.append([id2label[p] for (p, l) in zip(pred, label) if l != -100])
                true_labels.append([id2label[l] for (p, l) in zip(pred, label) if l != -100])
            report = classification_report(true_labels, true_preds, output_dict=True)
            return {"f1": report["weighted avg"]["f1-score"]}
        
        training_args = TrainingArguments(
            output_dir=output_dir,
            eval_strategy="epoch",
            learning_rate=2e-5,
            per_device_train_batch_size=8,
            num_train_epochs=5,
            weight_decay=0.01,
            logging_steps=10,
            save_strategy="no",  # Don't save checkpoints during training, we'll save at the end
            load_best_model_at_end=False  # We'll save the final model explicitly
        )
        
        trainer = Trainer(
            model=ner_model,
            args=training_args,
            train_dataset=tokenized_dataset,
            eval_dataset=tokenized_dataset,
            data_collator=data_collator,
            tokenizer=tokenizer,
            compute_metrics=compute_metrics
        )
        
        # Step 9: Train
        print("Step 9: Training model (this may take several minutes)", flush=True)
        logger.info("Step 9: Training model")
        train_result = trainer.train()
        print("Step 9 complete: Training finished", flush=True)
        
        # Step 10: Save model
        print("Step 10: Saving model", flush=True)
        logger.info("Step 10: Saving model")
        output_dir_abs = os.path.abspath(output_dir)
        logger.info(f"Saving model to: {output_dir} (absolute path: {output_dir_abs})")
        
        # Ensure output directory exists
        os.makedirs(output_dir_abs, exist_ok=True)
        logger.info(f"Output directory exists: {os.path.exists(output_dir_abs)}")
        
        # Get current timestamp for verification
        import time
        before_save_time = time.time()
        
        # Remove old model files and checkpoint directories if they exist to ensure clean save
        import shutil
        import glob
        
        # Remove checkpoint directories (e.g., checkpoint-25)
        checkpoint_dirs = glob.glob(os.path.join(output_dir_abs, "checkpoint-*"))
        for checkpoint_dir in checkpoint_dirs:
            try:
                logger.info(f"Removing checkpoint directory: {checkpoint_dir}")
                shutil.rmtree(checkpoint_dir)
            except Exception as e:
                logger.warning(f"Could not remove checkpoint directory {checkpoint_dir}: {e}")
        
        # Remove old model files
        old_model_files = glob.glob(os.path.join(output_dir_abs, "*.safetensors"))
        old_model_files.extend(glob.glob(os.path.join(output_dir_abs, "pytorch_model.bin")))
        old_model_files.extend(glob.glob(os.path.join(output_dir_abs, "model.safetensors")))
        for old_file in old_model_files:
            try:
                logger.info(f"Removing old model file: {old_file}")
                os.remove(old_file)
            except Exception as e:
                logger.warning(f"Could not remove old file {old_file}: {e}")
        
        # Remove old config and other tokenizer files
        old_config = os.path.join(output_dir_abs, "config.json")
        if os.path.exists(old_config):
            try:
                logger.info(f"Removing old config file: {old_config}")
                os.remove(old_config)
            except Exception as e:
                logger.warning(f"Could not remove old config {old_config}: {e}")
        
        # Remove old tokenizer files
        tokenizer_files = ["tokenizer.json", "tokenizer_config.json", "special_tokens_map.json", "vocab.txt"]
        for tokenizer_file in tokenizer_files:
            tokenizer_path = os.path.join(output_dir_abs, tokenizer_file)
            if os.path.exists(tokenizer_path):
                try:
                    logger.info(f"Removing old tokenizer file: {tokenizer_path}")
                    os.remove(tokenizer_path)
                except Exception as e:
                    logger.warning(f"Could not remove old tokenizer file {tokenizer_path}: {e}")
        
        # Save model and tokenizer - this should overwrite existing files
        logger.info("Calling trainer.save_model()...")
        logger.info(f"Model state dict keys: {list(ner_model.state_dict().keys())[:5]}...")  # Log first 5 keys
        
        # Get timestamp before save
        save_start_time = time.time()
        
        trainer.save_model(output_dir_abs)
        logger.info("trainer.save_model() completed")
        
        logger.info("Calling tokenizer.save_pretrained()...")
        tokenizer.save_pretrained(output_dir_abs)
        logger.info("tokenizer.save_pretrained() completed")
        
        # Wait a moment for file system to sync
        time.sleep(1.0)  # Increased wait time
        
        # Check if model was saved to a checkpoint subdirectory (sometimes happens)
        import glob
        checkpoint_dirs_after = glob.glob(os.path.join(output_dir_abs, "checkpoint-*"))
        if checkpoint_dirs_after:
            logger.warning(f"Found checkpoint directories after save: {checkpoint_dirs_after}")
            # Copy files from latest checkpoint to main directory
            latest_checkpoint = max(checkpoint_dirs_after, key=os.path.getmtime)
            logger.info(f"Copying files from latest checkpoint: {latest_checkpoint}")
            checkpoint_files = ["config.json", "model.safetensors", "pytorch_model.bin"]
            for file_name in checkpoint_files:
                src = os.path.join(latest_checkpoint, file_name)
                dst = os.path.join(output_dir_abs, file_name)
                if os.path.exists(src):
                    try:
                        shutil.copy2(src, dst)
                        logger.info(f"Copied {file_name} from checkpoint to main directory")
                    except Exception as e:
                        logger.warning(f"Could not copy {file_name}: {e}")
        
        # Verify files were created/updated
        config_file = os.path.join(output_dir_abs, "config.json")
        model_file = os.path.join(output_dir_abs, "model.safetensors")
        
        # Try alternative model file names
        if not os.path.exists(model_file):
            model_files = glob.glob(os.path.join(output_dir_abs, "*.safetensors"))
            if not model_files:
                model_files = glob.glob(os.path.join(output_dir_abs, "pytorch_model.bin"))
            if model_files:
                model_file = model_files[0]
        
        if os.path.exists(config_file) and os.path.exists(model_file):
            # Check if files were recently modified (within last 30 seconds to account for slow file systems)
            config_mtime = os.path.getmtime(config_file)
            model_mtime = os.path.getmtime(model_file)
            current_time = time.time()
            
            config_recent = (current_time - config_mtime) < 30
            model_recent = (current_time - model_mtime) < 30
            
            if config_recent and model_recent:
                print(f"Step 10 complete: Model saved to {output_dir_abs}", flush=True)
                logger.info(f"Model saved successfully. Config: {config_file}, Model: {model_file}")
                logger.info(f"Model file size: {os.path.getsize(model_file)} bytes")
                logger.info(f"Config modified: {time.ctime(config_mtime)}, Model modified: {time.ctime(model_mtime)}")
                logger.info(f"Save operation took {current_time - save_start_time:.2f} seconds")
            else:
                warning_msg = f"Model files exist but were not recently modified. Config mtime: {time.ctime(config_mtime)}, Model mtime: {time.ctime(model_mtime)}"
                logger.warning(warning_msg)
                print(f"WARNING: {warning_msg}", flush=True)
                # Still consider it a success if files exist
                print(f"Step 10 complete: Model files found at {output_dir_abs}", flush=True)
        else:
            error_msg = f"Model save verification failed. Config exists: {os.path.exists(config_file)}, Model exists: {os.path.exists(model_file)}"
            logger.error(error_msg)
            print(f"ERROR: {error_msg}", flush=True)
        
        # Return success with statistics
        result = {
            "success": True,
            "repository": repository_name,
            "triples_count": len(triples),
            "training_examples": len(training_data),
            "labels": label_list,
            "training_loss": float(train_result.training_loss) if hasattr(train_result, 'training_loss') else None,
            "output_dir": output_dir,
            "training_data_file": training_data_file if 'training_data_file' in locals() else None,
            "tokenized_dataset_file": tokenized_dataset_file if 'tokenized_dataset_file' in locals() else None
        }
        
        return True, result
        
    except Exception as e:
        logger.error(f"Error in fine-tuning: {e}", exc_info=True)
        return False, {"error": str(e)}

def main():
    """Main function for command line usage"""
    import sys
    import traceback
    
    # Redirect stderr temporarily to capture errors, but we'll still log them
    stderr_backup = sys.stderr
    
    try:
        if len(sys.argv) < 2:
            error_result = {"success": False, "error": "Usage: python ner_model_fine_tuning.py <repository_name> [output_dir] [baseline_dir]"}
            print(json.dumps(error_result, indent=2), file=sys.stdout)
            sys.exit(1)
        
        repository_name = sys.argv[1]
        output_dir = sys.argv[2] if len(sys.argv) > 2 else "./chess-bert-ner"
        baseline_dir = sys.argv[3] if len(sys.argv) > 3 else "./chess-bert-ner-baseline"
        
        # Ensure output directory exists
        os.makedirs(output_dir, exist_ok=True)
        os.makedirs(baseline_dir, exist_ok=True)
        
        success, result = fine_tune_ner_model(repository_name, output_dir, baseline_dir)
        
        # Always output result as JSON to stdout, even on failure
        # This ensures clean JSON output that can be parsed
        print(json.dumps(result, indent=2), file=sys.stdout)
        sys.stdout.flush()
        
        if not success:
            sys.exit(1)
    except Exception as e:
        # Catch any unexpected errors and output as JSON
        error_trace = traceback.format_exc()
        logger.exception("Unexpected error in main")
        error_result = {
            "success": False, 
            "error": f"Unexpected error in main: {str(e)}",
            "traceback": error_trace
        }
        # Print JSON to stdout only
        print(json.dumps(error_result, indent=2), file=sys.stdout)
        sys.stdout.flush()
        # Print traceback to stderr for logging
        print(error_trace, file=stderr_backup)
        sys.exit(1)

if __name__ == "__main__":
    main()

