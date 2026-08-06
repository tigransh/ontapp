package am.sci.ipia.lemp.ontapp.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TemporaryRdfStoreService {

    private final Map<String, String> chunkIdToRdf = new ConcurrentHashMap<>();
    private volatile String latestChunkId;
    private volatile String latestRdf;

    public void store(String chunkId, String rdfContent) {
        if (chunkId == null || rdfContent == null) return;
        chunkIdToRdf.put(chunkId, rdfContent);
        latestChunkId = chunkId;
        latestRdf = rdfContent;
    }

    public String getByChunkId(String chunkId) {
        if (chunkId == null) return null;
        return chunkIdToRdf.get(chunkId);
    }

    public String getLatestChunkId() {
        return latestChunkId;
    }

    public String getLatestRdf() {
        return latestRdf;
    }
}


