#!/bin/bash

# Install Python dependencies for the LEMP Ontology App using Conda
echo "Setting up LEMP Python environment with Conda..."

# Check if conda is available
if ! command -v conda &> /dev/null; then
    echo "Error: Conda is not installed or not in PATH"
    echo "Please install Miniconda or Anaconda first:"
    echo "  https://docs.conda.io/en/latest/miniconda.html"
    exit 1
fi

# Check if environment already exists
if conda env list | grep -q "^lemp "; then
    echo "LEMP environment already exists. Updating..."
    conda env update -f environment.yml
else
    echo "Creating new LEMP environment..."
    conda env create -f environment.yml
fi

# Activate environment and download spaCy model
echo "Activating LEMP environment and downloading spaCy model..."
eval "$(conda shell.bash hook)"
conda activate lemp

# Download spaCy English model
echo "Downloading spaCy English model..."
python -m spacy download en_core_web_sm

echo "Installation completed successfully!"
echo ""
echo "To use the LEMP environment:"
echo "  conda activate lemp"
echo ""
echo "The Spring Boot application will automatically use this environment."
