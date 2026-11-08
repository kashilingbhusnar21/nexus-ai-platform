package com.nexusai.platform.rag.advanced;

import com.nexusai.platform.dto.RagQueryResponse;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class Reranker {

    public List<RagQueryResponse.Source> rerank(String question, List<RagQueryResponse.Source> sources, int topN) {
        if (sources == null || sources.isEmpty()) {
            return List.of();
        }
        int limit = topN > 0 ? Math.min(topN, sources.size()) : sources.size();
        String q = question == null ? "" : question.toLowerCase();
        Map<String, ScoredSource> dedup = new LinkedHashMap<>();
        for (RagQueryResponse.Source s : sources) {
            String key = s.documentId() + "|" + s.chunkId();
            ScoredSource existing = dedup.get(key);
            double base = existing != null ? existing.score() : (s.score() != null ? s.score() : 0.0d);
            double boost = existing != null ? 0.5d : 0.0d;
            double qb = 0.0d;
            String snippet = s.snippet() != null ? s.snippet().toLowerCase() : "";
            String fileName = s.fileName() != null ? s.fileName().toLowerCase() : "";
            String[] terms = q.split("[^a-z0-9]+");
            for (String t : terms) {
                if (t.length() >= 2) {
                    if (snippet.contains(t)) qb += 0.3d;
                    if (fileName.contains(t)) qb += 0.2d;
                }
            }
            double finalScore = base + boost + qb;
            dedup.put(key, new ScoredSource(s, finalScore));
        }
        return dedup.values().stream()
                .sorted(Comparator.comparing(ScoredSource::score).reversed())
                .limit(limit)
                .map(ScoredSource::source)
                .toList();
    }

    private record ScoredSource(RagQueryResponse.Source source, double score) {
    }
}
