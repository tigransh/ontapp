#!/usr/bin/env python3
"""
RDF to BERT Processor
Converts RDF triples to BERT embeddings and generates natural language descriptions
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
        import rdflib
        import torch
        from transformers import BertTokenizer, BertModel
        import numpy as np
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
                    "torch>=1.12.0",
                    "transformers>=4.20.0",
                    "numpy>=1.21.0"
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
            
        return True

def load_bert_model():
    """Load BERT model and tokenizer"""
    try:
        from transformers import BertTokenizer, BertModel
        import torch
        
        # Load BERT model
        model_name = "bert-base-uncased"
        tokenizer = BertTokenizer.from_pretrained(model_name)
        model = BertModel.from_pretrained(model_name)
        
        logger.info("Loaded BERT model: {}", model_name)
        return model, tokenizer
        
    except Exception as e:
        logger.error(f"Error loading BERT model: {e}")
        return None, None

def rdf_to_bert_embeddings(rdf_file, output_file):
    """Convert RDF triples to BERT embeddings and generate descriptions"""
    try:
        import rdflib
        from transformers import BertTokenizer, BertModel
        import torch
        import numpy as np
        
        # Setup environment
        if not setup_environment():
            return False, "Failed to setup environment"
        
        # Load BERT model
        model, tokenizer = load_bert_model()
        if model is None:
            return False, "Failed to load BERT model"
        
        # Load RDF graph
        g = rdflib.Graph()
        g.parse(rdf_file, format="turtle")
        
        # Process RDF triples
        triples = []
        embeddings = []
        
        for s, p, o in g:
            # Convert triple to text
            subject_text = str(s).split("#")[-1] if "#" in str(s) else str(s)
            predicate_text = str(p).split("#")[-1] if "#" in str(p) else str(p)
            object_text = str(o).split("#")[-1] if "#" in str(o) else str(o)
            
            # Create natural language description
            description = f"{subject_text} {predicate_text} {object_text}"
            triples.append({
                "subject": str(s),
                "predicate": str(p),
                "object": str(o),
                "description": description
            })
            
            # Generate BERT embedding
            inputs = tokenizer(description, return_tensors="pt", padding=True, truncation=True, max_length=512)
            with torch.no_grad():
                outputs = model(**inputs)
                # Use the [CLS] token embedding
                embedding = outputs.last_hidden_state[:, 0, :].squeeze().numpy()
                embeddings.append(embedding.tolist())
        
        # Create result
        result = {
            "triples": triples,
            "embeddings": embeddings,
            "embedding_dimension": len(embeddings[0]) if embeddings else 0,
            "total_triples": len(triples)
        }
        
        # Save to file
        with open(output_file, 'w', encoding='utf-8') as f:
            json.dump(result, f, indent=2)
        
        return True, result
        
    except Exception as e:
        logger.error(f"Error in rdf_to_bert_embeddings: {e}")
        return False, str(e)

def main():
    """Main function for command line usage"""
    if len(sys.argv) != 3:
        print("Usage: python rdf_to_bert_processor.py <input_rdf_file> <output_json_file>")
        sys.exit(1)
    
    input_file = sys.argv[1]
    output_file = sys.argv[2]
    
    success, result = rdf_to_bert_embeddings(input_file, output_file)
    
    if success:
        print(json.dumps(result, indent=2))
    else:
        print(f"Error: {result}")
        sys.exit(1)

if __name__ == "__main__":
    main()
