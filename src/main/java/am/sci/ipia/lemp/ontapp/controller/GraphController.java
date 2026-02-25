package am.sci.ipia.lemp.ontapp.controller;

import am.sci.ipia.lemp.ontapp.dto.RepositoryInfoResponse;
import am.sci.ipia.lemp.ontapp.model.SparqlQuery;
import am.sci.ipia.lemp.ontapp.service.SparqlService;
import am.sci.ipia.lemp.ontapp.service.GraphService;
import am.sci.ipia.lemp.ontapp.util.UrlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Controller
public class GraphController {
    
    private static final Logger logger = LoggerFactory.getLogger(GraphController.class);
    
    @Autowired
    private SparqlService sparqlService;
    
    @Autowired
    private GraphService graphService;
    
    private final RestTemplate restTemplate = new RestTemplate();
    
    // SPARQL Query endpoints
    @PostMapping("/execute-sparql")
    public String executeSparqlQuery(@RequestParam String query, Model model) {
        logger.debug("Executing SPARQL query: {}", query);
        
        try {
            // Save query via API first
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(query, headers);
            
            ResponseEntity<SparqlQuery> saveResponse = restTemplate.postForEntity(
                UrlUtils.buildCollectionUrl("sparql"), request, SparqlQuery.class);
            
            if (!saveResponse.getStatusCode().is2xxSuccessful()) {
                throw new RuntimeException("Failed to save query via API");
            }
            
            // Execute query via API
            HttpEntity<String> executeRequest = new HttpEntity<>(query, headers);
            ResponseEntity<Map> executeResponse = restTemplate.postForEntity(
                UrlUtils.buildEndpointUrl("sparql", "execute"), executeRequest, Map.class);
            
            if (!executeResponse.getStatusCode().is2xxSuccessful()) {
                throw new RuntimeException("Failed to execute query via API");
            }
            
            Map<String, Object> result = executeResponse.getBody();
            
            // Process the result for table display
            if (result.containsKey("headers") && result.containsKey("rows")) {
                @SuppressWarnings("unchecked")
                List<String> resultHeaders = (List<String>) result.get("headers");
                @SuppressWarnings("unchecked")
                List<List<String>> dataRows = (List<List<String>>) result.get("rows");
                
                model.addAttribute("queryHeaders", resultHeaders.toArray(new String[0]));
                model.addAttribute("queryDataRows", dataRows);
                
                // Create JSON string for JavaScript
                StringBuilder jsonData = new StringBuilder();
                jsonData.append("{\"headers\":[");
                for (int i = 0; i < resultHeaders.size(); i++) {
                    if (i > 0) jsonData.append(",");
                    jsonData.append("\"").append(resultHeaders.get(i).replace("\"", "\\\"")).append("\"");
                }
                jsonData.append("],\"rows\":[");
                for (int i = 0; i < dataRows.size(); i++) {
                    if (i > 0) jsonData.append(",");
                    jsonData.append("[");
                    List<String> row = dataRows.get(i);
                    for (int j = 0; j < row.size(); j++) {
                        if (j > 0) jsonData.append(",");
                        jsonData.append("\"").append(row.get(j).replace("\"", "\\\"")).append("\"");
                    }
                    jsonData.append("]");
                }
                jsonData.append("]}");
                model.addAttribute("queryDataJson", jsonData.toString());
            }
            
            // Add the result to the model for immediate display
            model.addAttribute("queryResult", result.toString());
            model.addAttribute("executedQuery", query);
            
        } catch (Exception e) {
            logger.error("Error executing SPARQL query: {}", e.getMessage());
            
            // Add error to the model for immediate display
            model.addAttribute("queryError", "Error: " + e.getMessage());
            model.addAttribute("executedQuery", query);
        }
        
        return "forward:/";
    }
    
    @GetMapping("/sparql/{id}")
    public String viewSparqlQuery(@RequestParam String id, Model model) {
        SparqlQuery query = sparqlService.getQueryById(id);
        if (query != null) {
            model.addAttribute("query", query);
            return "sparql-details";
        }
        return "redirect:/";
    }
    
    @PostMapping("/delete-sparql")
    public String deleteSparqlQuery(@RequestParam String id) {
        logger.info("Deleting SPARQL query: {}", id);
        
        try {
            // Delete SPARQL query via API
            restTemplate.delete(UrlUtils.buildResourceUrl("sparql", id));
            logger.info("SPARQL query deleted successfully via API");
        } catch (Exception e) {
            logger.error("Error deleting SPARQL query via API: {}", e.getMessage());
        }
        
        return "redirect:/";
    }
    
    @GetMapping("/repository-info")
    @ResponseBody
    public RepositoryInfoResponse getRepositoryInfo() {
        try {
            // Get repository info via API
            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = restTemplate.getForEntity(
                UrlUtils.buildEndpointUrl("sparql", "repository/info"), (Class<Map<String, Object>>) (Class<?>) Map.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                Map<String, Object> info = response.getBody();
                if (info != null) {
                    return new RepositoryInfoResponse(
                        info.get("repository") != null ? info.get("repository").toString() : null,
                        info.get("size") != null ? info.get("size").toString() : null,
                        info.get("host") != null ? info.get("host").toString() : null,
                        info.get("port") != null ? info.get("port").toString() : null
                    );
                } else {
                    return new RepositoryInfoResponse("No repository info received from API");
                }
            } else {
                return new RepositoryInfoResponse("Error getting repository info from API");
            }
        } catch (Exception e) {
            logger.error("Error getting repository info: {}", e.getMessage());
            return new RepositoryInfoResponse("Error getting repository info: " + e.getMessage());
        }
    }
}
