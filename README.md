# LEMP Ontology App

A Spring Boot web application for processing knowledge chunks through Python-based NLP pipelines, with real-time status updates and interactive graph visualization.

## Features

- **Knowledge Chunk Management**: Add, view, and manage knowledge chunks
- **Python NLP Pipeline**: Text-to-RDF conversion using spaCy and BERT
- **Real-time Processing**: Live status updates during Python processing
- **Interactive Visualization**: D3.js-based graph visualization of RDF results
- **SPARQL Query Interface**: Execute queries against AllegroGraph
- **AllegroGraph Integration**: Store and query RDF data

## Prerequisites

- Java 17 or higher
- Maven 3.6 or higher
- Conda (Miniconda or Anaconda)
- AllegroGraph (for SPARQL queries)

## Setup

### 1. Install Conda Environment

```bash
# Run the installation script
./install_python_deps.sh
```

This will:
- Create a conda environment named "lemp"
- Install all required Python packages
- Download the spaCy English model

### 2. Configure AllegroGraph

Update `src/main/resources/application.yml` with your AllegroGraph settings:

```yaml
allegrograph:
  host: localhost
  port: 10035
  username: test
  password: xyzzy
  catalog: null
  repository: lemp2
```

### 3. Run the Application

```bash
mvn spring-boot:run
```

The application will be available at `http://localhost:8080`

## Usage

### Adding Knowledge Chunks

1. Navigate to the "Add Knowledge Chunk" section
2. Fill in the title, content, category, and domain
3. Click "Add Knowledge Chunk"

### Processing Knowledge Chunks

1. Click the "Process" button on any knowledge chunk
2. Watch the real-time status updates:
   - Setting up Python environment...
   - Loading BERT models...
   - Processing text with spaCy...
   - Extracting entities and relations...
   - Generating RDF triples...
3. The chunk will be marked as "Processed" when complete

### SPARQL Queries

1. Use the "Execute SPARQL Query" section to run queries
2. Results are displayed in a scrollable table
3. Click "Visualize" to see an interactive graph representation

## Architecture

### Backend Components

- **HomeController**: Main web interface and knowledge chunk management
- **GraphController**: SPARQL query execution and AllegroGraph integration
- **PythonController**: Python processing pipeline management
- **PythonProcessingService**: Executes Python scripts in conda environment
- **ProcessingStatusService**: Manages real-time processing status

### Python Components

- **text_to_rdf_processor.py**: Converts natural language to RDF using spaCy + BERT
- **rdf_to_bert_processor.py**: Converts RDF to BERT embeddings

### Frontend

- **Thymeleaf Templates**: Server-side rendering
- **Bootstrap 5**: Responsive UI components
- **D3.js**: Interactive graph visualization
- **AJAX Polling**: Real-time status updates

## Development

### Python Environment

The application uses a dedicated conda environment named "lemp" to ensure consistent Python dependencies.

To manually activate the environment:
```bash
conda activate lemp
```

To update dependencies:
```bash
conda env update -f environment.yml
```

### Adding New Python Dependencies

1. Update `environment.yml`
2. Run `conda env update -f environment.yml`
3. Test the changes

## Troubleshooting

### Python Dependencies

If you get "No module named 'rdflib'" errors:
1. Ensure conda is installed and in PATH
2. Run `./install_python_deps.sh`
3. Verify the lemp environment exists: `conda env list`

### AllegroGraph Connection

If SPARQL queries fail:
1. Ensure AllegroGraph is running
2. Check connection settings in `application.yml`
3. Verify the repository exists

### Processing Failures

If knowledge chunk processing fails:
1. Check the processing status in the UI
2. Look at the application logs for detailed error messages
3. Ensure the conda environment is properly set up

## License

This project is part of the LEMP (Learning Enhanced Multi-modal Processing) research initiative.
