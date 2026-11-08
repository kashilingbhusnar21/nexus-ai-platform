package com.nexusai.platform.rag.advanced;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Component
public class ContextCompressor {

    public String compress(List<String> chunks, int targetChars) {
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        int target = targetChars > 0 ? targetChars : 4000;
        StringBuilder sb = new StringBuilder();
        List<String> cleaned = new ArrayList<>();
        for (String c : chunks) {
            if (c == null) {
                continue;
            }
            String s = c.trim().replaceAll("\\s+", " ");
            if (!s.isEmpty()) {
                cleaned.add(s);
            }
        }
        if (cleaned.isEmpty()) {
            return "";
        }
        int totalChars = cleaned.stream().mapToInt(String::length).sum();
        if (totalChars <= target) {
            for (int i = 0; i < cleaned.size(); i++) {
                if (i > 0) sb.append("\n\n");
                sb.append("[chunk ").append(i + 1).append("]\n").append(cleaned.get(i));
            }
            return sb.toString().trim();
        }
        int budgetPerChunk = Math.max(120, target / cleaned.size());
        for (int i = 0; i < cleaned.size(); i++) {
            String s = cleaned.get(i);
            String head = s.length() <= budgetPerChunk
                    ? s
                    : truncateAtSentence(s, budgetPerChunk);
            if (!sb.isEmpty()) sb.append("\n\n");
            sb.append("[chunk ").append(i + 1).append(" excerpt]\n").append(head);
            if (sb.length() >= target) {
                break;
            }
        }
        String out = sb.toString();
        return out.length() > target ? out.substring(0, target) : out;
    }

    private String truncateAtSentence(String s, int budget) {
        if (s.length() <= budget) return s;
        int cutoff = budget;
        String boundaries = ".!?\n。";
        int last = -1;
        for (int i = 0; i < Math.min(s.length(), budget + 40); i++) {
            char c = s.charAt(i);
            if (boundaries.indexOf(c) >= 0 && i <= budget + 20) {
                last = i + 1;
            }
            if (i >= budget && last > 0) {
                cutoff = last;
                break;
            }
        }
        if (cutoff <= 0) cutoff = budget;
        String head = s.substring(0, Math.min(s.length(), cutoff)).trim();
        if (head.isEmpty() || boundaries.indexOf(head.charAt(head.length() - 1)) < 0) {
            if (head.length() > 3) head = head.substring(0, head.length() - 3) + "...";
            else head = head + "...";
        }
        return head;
    }
}
