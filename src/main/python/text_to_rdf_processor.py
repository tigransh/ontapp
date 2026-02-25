#!/usr/bin/env python3
"""
Text to RDF Processor
Converts natural language text to RDF triples using BERT models and spaCy
"""

import sys
import json
import os
import tempfile
from pathlib import Path
import subprocess
import logging

# Configure logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

def setup_environment():
    """Setup the Python environment and install required packages"""
    try:
        import spacy
        import torch
        from transformers import BertTokenizer, BertForTokenClassification, BertForSequenceClassification
        from rdflib import Graph, Namespace, URIRef
        logger.info("All required packages are available")
        return True
    except ImportError as e:
        logger.error(f"Missing required package: {e}")
        logger.info("Installing required packages...")
        
        # Try to install from requirements.txt first
        try:
            requirements_path = os.path.join(os.path.dirname(__file__), "..", "..", "requirements.txt")
            if os.path.exists(requirements_path):
                logger.info("Installing from requirements.txt")
                subprocess.check_call([sys.executable, "-m", "pip", "install", "-r", requirements_path])
            else:
                # Fallback to individual package installation
                packages = [
                    "rdflib>=7.0.0",
                    "spacy>=3.4.0", 
                    "torch>=1.12.0",
                    "transformers>=4.20.0",
                    "numpy>=1.21.0",
                    "seqeval>=1.2.0",
                    "datasets>=2.0.0"
                ]
                
                for package in packages:
                    try:
                        subprocess.check_call([sys.executable, "-m", "pip", "install", package])
                        logger.info(f"Installed {package}")
                    except subprocess.CalledProcessError as e:
                        logger.error(f"Failed to install {package}: {e}")
                        return False
        except subprocess.CalledProcessError as e:
            logger.error(f"Failed to install packages: {e}")
            return False
        
        # Download spaCy model
        try:
            subprocess.check_call([sys.executable, "-m", "spacy", "download", "en_core_web_sm"])
            logger.info("Downloaded spaCy English model")
        except subprocess.CalledProcessError as e:
            logger.error(f"Failed to download spaCy model: {e}")
            return False
            
        return True

def load_models():
    """Load the BERT models for NER and relation classification"""
    try:
        import torch
        from transformers import BertTokenizer, BertForTokenClassification, BertForSequenceClassification
        
        # Load NER model
        ner_model_path = "./ner-bert-chess"
        if os.path.exists(ner_model_path):
            ner_model = BertForTokenClassification.from_pretrained(ner_model_path)
            ner_tokenizer = BertTokenizer.from_pretrained("bert-base-uncased")
            logger.info("Loaded NER model")
        else:
            logger.warning("NER model not found, using base BERT model")
            ner_model = BertForTokenClassification.from_pretrained("bert-base-uncased", num_labels=3)
            ner_tokenizer = BertTokenizer.from_pretrained("bert-base-uncased")
        
        # Load relation model
        rel_model_path = "./bert-relation-chess"
        if os.path.exists(rel_model_path):
            rel_model = BertForSequenceClassification.from_pretrained(rel_model_path)
            rel_tokenizer = BertTokenizer.from_pretrained("bert-base-uncased")
            logger.info("Loaded relation model")
        else:
            logger.warning("Relation model not found, using base BERT model")
            rel_model = BertForSequenceClassification.from_pretrained("bert-base-uncased", num_labels=2)
            rel_tokenizer = BertTokenizer.from_pretrained("bert-base-uncased")
        
        return ner_model, ner_tokenizer, rel_model, rel_tokenizer
        
    except Exception as e:
        logger.error(f"Error loading models: {e}")
        return None, None, None, None

def create_spacy_pipeline(ner_model, ner_tokenizer, rel_model, rel_tokenizer):
    """Create spaCy pipeline with BERT components"""
    try:
        import spacy
        from spacy.tokens import Doc
        from spacy.language import Language
        import torch
        
        # Load spaCy model
        nlp = spacy.load("en_core_web_sm")
        
        # NER Component
        @Language.component("bert_ner")
        def bert_ner_component(doc: Doc) -> Doc:
            tokens = [token.text for token in doc]
            inputs = ner_tokenizer(tokens, is_split_into_words=True, return_tensors="pt", truncation=True, padding=True)
            outputs = ner_model(**inputs)
            preds = torch.argmax(outputs.logits, dim=-1).squeeze().tolist()

            id2label = ner_model.config.id2label
            entities = []
            for i, label_id in enumerate(preds):
                label = id2label[label_id]
                if label != "O" and label != -100:
                    start = doc[i].idx
                    end = start + len(doc[i])
                    entities.append(doc.char_span(start, end, label=label))

            doc.ents = [ent for ent in entities if ent is not None]
            return doc

        # Relation Component
        @Language.component("bert_rel")
        def bert_relation_component(doc: Doc) -> Doc:
            ents = list(doc.ents)
            relations = []
            
            for i in range(len(ents)):
                for j in range(len(ents)):
                    if i == j:
                        continue

                    e1, e2 = ents[i], ents[j]
                    input_text = f"{e1.text} [SEP] {e2.text} [SEP] {doc.text}"

                    inputs = rel_tokenizer(input_text, return_tensors="pt", truncation=True, padding=True)
                    outputs = rel_model(**inputs)
                    pred = torch.argmax(outputs.logits, dim=-1).item()
                    label = rel_model.config.id2label[pred]

                    relations.append((e1.text, e2.text, label))

            doc._.relations = relations
            return doc

        # Register extension field for relations
        if not Doc.has_extension("relations"):
            Doc.set_extension("relations", default=[])

        # Add components
        nlp.add_pipe("bert_ner", last=True)
        nlp.add_pipe("bert_rel", last=True)
        
        return nlp
        
    except Exception as e:
        logger.error(f"Error creating spaCy pipeline: {e}")
        return None

def text_to_rdf(text, output_file):
    """Convert text to RDF triples and save to file"""
    try:
        from rdflib import Graph, Namespace, URIRef, RDF
        
        print("STATUS: Setting up Python environment...")
        # Setup environment
        if not setup_environment():
            return False, "Failed to setup environment"
        
        print("STATUS: Loading BERT models...")
        # Load models
        ner_model, ner_tokenizer, rel_model, rel_tokenizer = load_models()
        if ner_model is None:
            return False, "Failed to load models"
        else:
            try:
                ner_labels = getattr(ner_model.config, 'id2label', {})
                rel_labels = getattr(rel_model.config, 'id2label', {})
                print(f"STATUS: Models loaded (NER labels: {len(ner_labels)}, REL labels: {len(rel_labels)})")
            except Exception as _:
                print("STATUS: Models loaded")
        
        print("STATUS: Creating spaCy pipeline...")
        # Create spaCy pipeline
        nlp = create_spacy_pipeline(ner_model, ner_tokenizer, rel_model, rel_tokenizer)
        if nlp is None:
            return False, "Failed to create spaCy pipeline"
        else:
            print("STATUS: spaCy pipeline ready")
        
        print("STATUS: Processing text with spaCy...")
        # Process text with spaCy - handle potential tokenization errors
        try:
            doc = nlp(text)
            print("STATUS: spaCy processing completed successfully")
            try:
                print(f"STATUS: spaCy tokens: {len([t for t in doc])}")
            except Exception as _:
                pass
        except Exception as spacy_error:
            print(f"STATUS: spaCy processing failed: {spacy_error}, using simple processing")
            logger.warning(f"spaCy processing failed: {spacy_error}, using simple processing")
            # Fallback: create a simple document-like structure
            words = text.split()
            entities = []
            for i, word in enumerate(words):
                if len(word) > 3:  # Only consider words longer than 3 characters
                    entities.append({
                        "text": word,
                        "label": "NOUN",  # Default label
                        "start": text.find(word),
                        "end": text.find(word) + len(word)
                    })
            
            print("STATUS: Creating RDF output...")
            # Create enhanced RDF output with entities
            rdf_output = f"""@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
@prefix chess: <http://ipia.sci.am/lemp/chess#> .
@prefix owl: <http://www.w3.org/2002/07/owl#> .

# Text processing result
chess:text rdf:type rdfs:Resource ;
    rdfs:label "{text}" .

# Extracted entities
"""
            
            # Add entity triples
            for i, entity in enumerate(entities):
                entity_uri = f"chess:entity_{i}"
                rdf_output += f"{entity_uri} rdf:type rdfs:Resource ;\n"
                rdf_output += f"    rdfs:label \"{entity['text']}\" ;\n"
                rdf_output += f"    rdfs:comment \"Entity of type {entity['label']}\" .\n\n"
            
            print("STATUS: Saving RDF to file...")
            # Save to file
            with open(output_file, 'w', encoding='utf-8') as f:
                f.write(rdf_output)
            
            print("STATUS: Processing completed successfully")
            return True, {"text": text, "entities": entities, "relations": [], "rdf_file": output_file, "triple_count": len(entities) + 1}
        
        print("STATUS: Extracting entities and relations...")
        # Create RDF graph
        CHESS = Namespace("http://ipia.sci.am/lemp/chess#")
        rdf_graph = Graph()
        rdf_graph.bind("chess", CHESS)
        
        # Extract entities and relations
        entities = []
        for ent in doc.ents:
            entities.append({
                "text": ent.text,
                "label": ent.label_,
                "start": ent.start_char,
                "end": ent.end_char
            })
        
        print(f"STATUS: Found {len(entities)} entities")
        try:
            if len(entities) > 0:
                sample_ents = ", ".join([e["text"] for e in entities[:5]])
                print(f"STATUS: Entities sample: {sample_ents}")
        except Exception as _:
            pass
        
        relations = []
        for subj, obj, rel in doc._.relations:
            if rel != "no_relation":
                # Create RDF triple
                subj_uri = URIRef(CHESS[str(subj).replace(" ", "_")])
                pred_uri = URIRef(CHESS[rel])
                obj_uri = URIRef(CHESS[str(obj).replace(" ", "_")])
                rdf_graph.add((subj_uri, pred_uri, obj_uri))
                
                relations.append({
                    "subject": subj,
                    "object": obj,
                    "relation": rel
                })
        
        print(f"STATUS: Found {len(relations)} relations")
        try:
            if len(relations) > 0:
                sample_rels = ", ".join([f"{r['subject']} -{r['relation']}> {r['object']}" for r in relations[:5]])
                print(f"STATUS: Relations sample: {sample_rels}")
        except Exception as _:
            pass
        
        print("STATUS: Generating RDF triples...")
        # Serialize RDF to Turtle format
        rdf_output = rdf_graph.serialize(format="turtle")
        
        print("STATUS: Saving RDF to file...")
        # Save to file
        with open(output_file, 'w', encoding='utf-8') as f:
            f.write(rdf_output.decode("utf-8") if hasattr(rdf_output, 'decode') else rdf_output)
        try:
            triple_count = len(rdf_graph)
        except Exception:
            triple_count = 0
        print(f"STATUS: RDF triple count: {triple_count}")
        
        print("STATUS: Processing completed successfully")
        # Create result summary
        result = {
            "text": text,
            "entities": entities,
            "relations": relations,
            "rdf_file": output_file,
            "triple_count": len(rdf_graph)
        }
        
        return True, result
        
    except Exception as e:
        logger.error(f"Error in text_to_rdf: {e}")
        return False, str(e)

def main():
    """Main function for command line usage"""
    if len(sys.argv) != 3:
        print("Usage: python text_to_rdf_processor.py <input_text> <output_file>")
        sys.exit(1)
    
    input_text = sys.argv[1]
    output_file = sys.argv[2]
    
    success, result = text_to_rdf(input_text, output_file)
    
    if success:
        print(json.dumps(result, indent=2))
    else:
        print(f"Error: {result}")
        sys.exit(1)

if __name__ == "__main__":
    main()
