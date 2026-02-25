package am.sci.ipia.lemp.ontapp.api;

import am.sci.ipia.lemp.ontapp.model.SparqlQuery;
import am.sci.ipia.lemp.ontapp.service.GraphService;
import am.sci.ipia.lemp.ontapp.service.SparqlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sparql")
@Tag(name = "SPARQL", description = "API for SPARQL query operations")
public class SparqlApiController {

    @Autowired
    private SparqlService sparqlService;

    @Autowired
    private GraphService graphService;

    @GetMapping
    @Operation(summary = "Get all SPARQL queries", description = "Retrieve all saved SPARQL queries")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successfully retrieved queries",
                    content = @Content(schema = @Schema(implementation = SparqlQuery.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<List<SparqlQuery>> getAllQueries() {
        try {
            List<SparqlQuery> queries = sparqlService.getAllQueries();
            return ResponseEntity.ok(queries);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping
    @Operation(summary = "Create a new SPARQL query", description = "Save a new SPARQL query")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Query created successfully",
                    content = @Content(schema = @Schema(implementation = SparqlQuery.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<SparqlQuery> createQuery(
            @Parameter(description = "SPARQL query content", required = true)
            @RequestBody String query) {
        try {
            SparqlQuery sparqlQuery = sparqlService.saveQuery(query);
            return ResponseEntity.status(HttpStatus.CREATED).body(sparqlQuery);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/execute")
    @Operation(summary = "Execute SPARQL query", description = "Execute a SPARQL query against AllegroGraph and return results")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Query executed successfully",
                    content = @Content(schema = @Schema(implementation = Map.class))),
            @ApiResponse(responseCode = "400", description = "Invalid query"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Map<String, Object>> executeQuery(
            @Parameter(description = "SPARQL query to execute", required = true)
            @RequestBody String query) {
        try {
            Map<String, Object> result = graphService.executeSparqlQuery(query);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get query by ID", description = "Retrieve a specific SPARQL query by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Query found",
                    content = @Content(schema = @Schema(implementation = SparqlQuery.class))),
            @ApiResponse(responseCode = "404", description = "Query not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<SparqlQuery> getQueryById(
            @Parameter(description = "Query ID", required = true)
            @PathVariable Long id) {
        try {
            SparqlQuery query = sparqlService.getQueryById(id);
            if (query != null) {
                return ResponseEntity.ok(query);
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete query", description = "Delete a SPARQL query by its ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Query deleted successfully"),
            @ApiResponse(responseCode = "404", description = "Query not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Void> deleteQuery(
            @Parameter(description = "Query ID", required = true)
            @PathVariable Long id) {
        try {
            boolean deleted = sparqlService.deleteQuery(id);
            if (deleted) {
                return ResponseEntity.noContent().build();
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/repository/info")
    @Operation(summary = "Get repository information", description = "Get information about the AllegroGraph repository")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Repository information retrieved successfully",
                    content = @Content(schema = @Schema(implementation = Map.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Map<String, Object>> getRepositoryInfo() {
        try {
            Map<String, Object> info = graphService.getRepositoryInfoMap();
            return ResponseEntity.ok(info);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/repositories")
    @Operation(summary = "List all repositories", description = "Get a list of all AllegroGraph repositories")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Repositories retrieved successfully",
                    content = @Content(schema = @Schema(implementation = List.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<List<String>> listRepositories() {
        try {
            List<String> repositories = graphService.listRepositories();
            return ResponseEntity.ok(repositories);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/repositories")
    @Operation(summary = "Create a new repository", description = "Create a new AllegroGraph repository")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Repository created successfully"),
            @ApiResponse(responseCode = "400", description = "Repository already exists or invalid name"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Void> createRepository(
            @Parameter(description = "Repository name", required = true)
            @RequestParam String name) {
        try {
            boolean created = graphService.createRepository(name);
            if (created) {
                return ResponseEntity.status(HttpStatus.CREATED).build();
            } else {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/repository/switch")
    @Operation(summary = "Switch current repository", description = "Switch to a different AllegroGraph repository")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Repository switched successfully"),
            @ApiResponse(responseCode = "400", description = "Repository does not exist"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Void> switchRepository(
            @Parameter(description = "Repository name", required = true)
            @RequestParam String name) {
        try {
            List<String> repositories = graphService.listRepositories();
            if (repositories.contains(name)) {
                graphService.setCurrentRepository(name);
                return ResponseEntity.ok().build();
            } else {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/repository/current")
    @Operation(summary = "Get current repository", description = "Get the name of the currently active repository")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Current repository retrieved successfully",
                    content = @Content(schema = @Schema(implementation = String.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<String> getCurrentRepository() {
        try {
            String currentRepo = graphService.getCurrentRepository();
            return ResponseEntity.ok(currentRepo);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}
