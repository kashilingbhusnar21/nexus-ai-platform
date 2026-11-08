package com.nexusai.platform.prompt;

import com.nexusai.platform.exception.SwResourceNotFoundException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class PromptResourceService {

    public static final String CHAT_SYSTEM = "chat-system";
    public static final String RAG_SYSTEM = "rag-system";
    public static final String SUMMARIZATION = "summarization";
    public static final String CLASSIFICATION = "classification";
    public static final String SQL_GENERATION = "sql-generation";
    public static final String EXTRACTION = "extraction";
    public static final String IMAGE_ANALYSIS = "image-analysis";

    public static final Set<String> KNOWN_TEMPLATES = Set.of(
            CHAT_SYSTEM, RAG_SYSTEM, SUMMARIZATION, CLASSIFICATION, SQL_GENERATION, EXTRACTION, IMAGE_ANALYSIS
    );

    private final Map<String, String> templates = new HashMap<>();

    @PostConstruct
    void load() {
        for (String name : KNOWN_TEMPLATES) {
            templates.put(name, loadResource("prompts/" + name + ".st"));
        }
    }

    public String getTemplate(String name) {
        String t = templates.get(name);
        if (t == null) {
            throw new SwResourceNotFoundException("Prompt template not found: " + name);
        }
        return t;
    }

    public Set<String> templateNames() {
        return KNOWN_TEMPLATES;
    }

    public String resolve(String name, Map<String, Object> variables) {
        String template = getTemplate(name);
        if (variables == null || variables.isEmpty()) {
            return template;
        }
        String result = template;
        for (Map.Entry<String, Object> e : variables.entrySet()) {
            String key = "{" + e.getKey() + "}";
            Object v = e.getValue();
            result = result.replace(key, v == null ? "" : v.toString());
        }
        return result;
    }

    private String loadResource(String path) {
        try {
            ClassPathResource res = new ClassPathResource(path);
            if (!res.exists()) {
                log.warn("Prompt resource missing: {}", path);
                return "";
            }
            try (var in = res.getInputStream()) {
                return StreamUtils.copyToString(in, StandardCharsets.UTF_8);
            }
        } catch (IOException ioe) {
            log.error("Failed to load prompt {}", path, ioe);
            return "";
        }
    }
}
