package am.sci.ipia.lemp.ontapp.service;

import am.sci.ipia.lemp.ontapp.model.KnowledgeChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class KnowledgeChunkService {
    
    private static final Logger logger = LoggerFactory.getLogger(KnowledgeChunkService.class);
    private final ConcurrentMap<String, KnowledgeChunk> knowledgeChunks = new ConcurrentHashMap<>();
    
    public KnowledgeChunk saveKnowledgeChunk(KnowledgeChunk chunk) {
        logger.debug("Saving knowledge chunk: {}", chunk.getTitle());
        
        // Generate simple SPARQL representation
        String sparqlRep = generateSparqlRepresentation(chunk);
        chunk.setSparqlRepresentation(sparqlRep);
        chunk.setProcessed(false); // Will be processed by PythonController
        
        knowledgeChunks.put(chunk.getId(), chunk);
        
        logger.info("Knowledge chunk saved successfully. ID: {}", chunk.getId());
        return chunk;
    }
    
    public List<KnowledgeChunk> getAllKnowledgeChunks() {
        return new ArrayList<>(knowledgeChunks.values());
    }
    
    public KnowledgeChunk getKnowledgeChunkById(String id) {
        return knowledgeChunks.get(id);
    }
    
    
    public List<KnowledgeChunk> getUnprocessedChunks() {
        return knowledgeChunks.values().stream()
                .filter(chunk -> !chunk.isProcessed())
                .toList();
    }
    
    public void markAsProcessed(String id) {
        KnowledgeChunk chunk = knowledgeChunks.get(id);
        if (chunk != null) {
            chunk.setProcessed(true);
            logger.info("Knowledge chunk marked as processed. ID: {}", id);
        }
    }
    
    public KnowledgeChunk saveKnowledgeChunk(String content) {
        return saveKnowledgeChunk(content, null);
    }

    public KnowledgeChunk saveKnowledgeChunk(String content, String repository) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setContent(content);
        chunk.setRepository(repository);
        chunk.setTitle("Knowledge Chunk " + System.currentTimeMillis());
        chunk.setCategory("General");
        chunk.setDomain("General");
        return saveKnowledgeChunk(chunk);
    }
    
    public boolean updateKnowledgeChunk(KnowledgeChunk chunk) {
        if (knowledgeChunks.containsKey(chunk.getId())) {
            knowledgeChunks.put(chunk.getId(), chunk);
            logger.info("Knowledge chunk updated. ID: {}", chunk.getId());
            return true;
        }
        return false;
    }
    
    public boolean deleteKnowledgeChunk(String id) {
        KnowledgeChunk removed = knowledgeChunks.remove(id);
        if (removed != null) {
            logger.info("Knowledge chunk deleted. ID: {}", id);
            return true;
        }
        return false;
    }
    
    private String generateSparqlRepresentation(KnowledgeChunk chunk) {
        // Generate a simple SPARQL representation of the knowledge chunk
        StringBuilder sparql = new StringBuilder();
        sparql.append("# Knowledge Chunk: ").append(chunk.getTitle()).append("\n");
        sparql.append("# Domain: ").append(chunk.getDomain()).append("\n");
        sparql.append("# Category: ").append(chunk.getCategory()).append("\n\n");
        
        // Create a simple RDF representation
        String subject = "ex:knowledgeChunk_" + chunk.getId().replace("-", "_");
        sparql.append("@prefix ex: <http://example.org/> .\n");
        sparql.append("@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .\n");
        sparql.append("@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n\n");
        
        sparql.append(subject).append(" rdf:type ex:KnowledgeChunk ;\n");
        sparql.append("    rdfs:label \"").append(chunk.getTitle()).append("\" ;\n");
        sparql.append("    ex:hasContent \"").append(chunk.getContent().replace("\"", "\\\"")).append("\" ;\n");
        sparql.append("    ex:hasCategory \"").append(chunk.getCategory()).append("\" ;\n");
        sparql.append("    ex:hasDomain \"").append(chunk.getDomain()).append("\" ;\n");
        sparql.append("    ex:createdAt \"").append(chunk.getTimestamp()).append("\" .\n");
        
        return sparql.toString();
    }
}
