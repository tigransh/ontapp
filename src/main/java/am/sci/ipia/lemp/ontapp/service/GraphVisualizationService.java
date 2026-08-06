package am.sci.ipia.lemp.ontapp.service;

import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class GraphVisualizationService {

    public Map<String, Object> turtleToForceGraph(String turtle) {
        return parseRdfToForceGraph(turtle, false);
    }

    public Map<String, Object> ntriplesToForceGraph(String ntriples) {
        return parseRdfToForceGraph(ntriples, true);
    }

    private Map<String, Object> parseRdfToForceGraph(String rdf, boolean isNTriples) {
        // Parse RDF (Turtle or N-Triples) to force graph format
        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> links = new ArrayList<>();
        Map<String, Integer> idIndex = new HashMap<>();

        String[] lines = rdf.split("\\r?\\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("@")) continue;
            if (!line.endsWith(".")) continue;

            // Remove the trailing dot
            String triple = line.substring(0, line.length() - 1).trim();

            String[] parts;
            if (isNTriples) {
                // N-Triples format: <subject> <predicate> <object>
                parts = triple.split("\\s+", 3);
            } else {
                // Turtle format: may have prefixes, try simple split first
                parts = triple.split("\\s+", 3);
            }

            if (parts.length < 3) continue;

            String s = parts[0];
            String p = parts[1];
            String o = parts[2];

            int si = idIndex.computeIfAbsent(s, k -> { nodes.add(node(k)); return nodes.size() - 1; });
            int oi = idIndex.computeIfAbsent(o, k -> { nodes.add(node(k)); return nodes.size() - 1; });
            Map<String, Object> link = new HashMap<>();
            link.put("source", si);
            link.put("target", oi);
            link.put("label", simplify(p));
            links.add(link);
        }

        Map<String, Object> graph = new HashMap<>();
        graph.put("nodes", nodes);
        graph.put("links", links);
        return graph;
    }

    private Map<String, Object> node(String id) {
        Map<String, Object> n = new HashMap<>();
        n.put("id", id);
        n.put("label", simplify(id));
        return n;
    }

    private String simplify(String v) {
        if (v.startsWith("<") && v.endsWith(">")) return v.substring(1, v.length() - 1);
        return v.replace('"',' ').trim();
    }
}


