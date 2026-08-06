package am.sci.ipia.lemp.ontapp.service;

import am.sci.ipia.lemp.ontapp.model.SparqlQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class SparqlService {
    
    private static final Logger logger = LoggerFactory.getLogger(SparqlService.class);
    private final ConcurrentMap<String, SparqlQuery> queries = new ConcurrentHashMap<>();
    
    public SparqlQuery executeQuery(SparqlQuery sparqlQuery) {
        logger.debug("Executing SPARQL query: {}", sparqlQuery.getQuery());
        
        try {
            // Simulate SPARQL query execution
            // In a real implementation, this would connect to a SPARQL endpoint
            String result = simulateSparqlExecution(sparqlQuery.getQuery());
            
            sparqlQuery.setResult(result);
            sparqlQuery.setExecuted(true);
            
            queries.put(sparqlQuery.getId(), sparqlQuery);
            
            logger.info("SPARQL query executed successfully. Query ID: {}", sparqlQuery.getId());
            return sparqlQuery;
            
        } catch (Exception e) {
            logger.error("Error executing SPARQL query: {}", e.getMessage());
            sparqlQuery.setResult("Error: " + e.getMessage());
            sparqlQuery.setExecuted(false);
            return sparqlQuery;
        }
    }
    
    public SparqlQuery saveQuery(SparqlQuery sparqlQuery) {
        logger.debug("Saving SPARQL query: {}", sparqlQuery.getQuery());
        queries.put(sparqlQuery.getId(), sparqlQuery);
        logger.info("SPARQL query saved successfully. Query ID: {}", sparqlQuery.getId());
        return sparqlQuery;
    }
    
    public SparqlQuery saveQuery(String query) {
        SparqlQuery sparqlQuery = new SparqlQuery(query, "SPARQL Query");
        return saveQuery(sparqlQuery);
    }
    
    public List<SparqlQuery> getAllQueries() {
        return new ArrayList<>(queries.values());
    }
    
    public SparqlQuery getQueryById(String id) {
        return queries.get(id);
    }
    
    public SparqlQuery getQueryById(Long id) {
        return queries.get(id.toString());
    }
    
    public void deleteQuery(String id) {
        queries.remove(id);
        logger.info("SPARQL query deleted. Query ID: {}", id);
    }
    
    public boolean deleteQuery(Long id) {
        SparqlQuery removed = queries.remove(id.toString());
        if (removed != null) {
            logger.info("SPARQL query deleted. Query ID: {}", id);
            return true;
        }
        return false;
    }
    
    private String simulateSparqlExecution(String query) {
        // Simulate different types of SPARQL queries
        if (query.toLowerCase().contains("select")) {
            return simulateSelectQuery(query);
        } else if (query.toLowerCase().contains("construct")) {
            return simulateConstructQuery(query);
        } else if (query.toLowerCase().contains("ask")) {
            return simulateAskQuery(query);
        } else {
            return "Unknown query type. Supported types: SELECT, CONSTRUCT, ASK";
        }
    }
    
    private String simulateSelectQuery(String query) {
        return """
            {
              "head": {
                "vars": ["subject", "predicate", "object"]
              },
              "results": {
                "bindings": [
                  {
                    "subject": {"type": "uri", "value": "http://example.org/entity1"},
                    "predicate": {"type": "uri", "value": "http://example.org/hasProperty"},
                    "object": {"type": "literal", "value": "Sample Value 1"}
                  },
                  {
                    "subject": {"type": "uri", "value": "http://example.org/entity2"},
                    "predicate": {"type": "uri", "value": "http://example.org/hasProperty"},
                    "object": {"type": "literal", "value": "Sample Value 2"}
                  }
                ]
              }
            }
            """;
    }
    
    private String simulateConstructQuery(String query) {
        return """
            @prefix ex: <http://example.org/> .
            @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            
            ex:entity1 ex:hasProperty "Sample Value 1" .
            ex:entity2 ex:hasProperty "Sample Value 2" .
            """;
    }
    
    private String simulateAskQuery(String query) {
        return "true";
    }
}
