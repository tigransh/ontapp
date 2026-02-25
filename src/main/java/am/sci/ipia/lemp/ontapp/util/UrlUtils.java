package am.sci.ipia.lemp.ontapp.util;

import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/**
 * Utility class for building URLs safely and consistently
 */
public class UrlUtils {
    
    private static final String API_BASE_URL = "http://localhost:8080/api";
    
    /**
     * Builds a URL by appending path segments to the base API URL
     * 
     * @param pathSegments the path segments to append
     * @return the complete URL
     */
    public static String buildApiUrl(String... pathSegments) {
        return UriComponentsBuilder.fromHttpUrl(API_BASE_URL)
                .pathSegment(pathSegments)
                .build()
                .toUriString();
    }
    
    /**
     * Builds a URL with query parameters
     * 
     * @param pathSegments the path segments
     * @param queryParams the query parameters
     * @return the complete URL with query parameters
     */
    public static String buildApiUrlWithParams(String[] pathSegments, Map<String, String> queryParams) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(API_BASE_URL)
                .pathSegment(pathSegments);
        
        if (queryParams != null) {
            queryParams.forEach(builder::queryParam);
        }
        
        return builder.build().toUriString();
    }
    
    /**
     * Builds a URL for a specific resource by ID
     * 
     * @param resource the resource name (e.g., "knowledge-chunks", "sparql")
     * @param id the resource ID
     * @return the complete URL
     */
    public static String buildResourceUrl(String resource, String id) {
        return buildApiUrl(resource, id);
    }
    
    /**
     * Builds a URL for a specific resource action
     * 
     * @param resource the resource name
     * @param id the resource ID
     * @param action the action (e.g., "process", "status", "rdf")
     * @return the complete URL
     */
    public static String buildResourceActionUrl(String resource, String id, String action) {
        return buildApiUrl(resource, id, action);
    }
    
    /**
     * Builds a URL for a collection endpoint
     * 
     * @param resource the resource name
     * @return the complete URL
     */
    public static String buildCollectionUrl(String resource) {
        return buildApiUrl(resource);
    }
    
    /**
     * Builds a URL for a specific endpoint
     * 
     * @param resource the resource name
     * @param endpoint the endpoint (e.g., "execute", "repository/info")
     * @return the complete URL
     */
    public static String buildEndpointUrl(String resource, String endpoint) {
        return buildApiUrl(resource, endpoint);
    }
    
    /**
     * Gets the base API URL
     * 
     * @return the base API URL
     */
    public static String getBaseApiUrl() {
        return API_BASE_URL;
    }
}
