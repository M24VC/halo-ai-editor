package run.halo.haloai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Parses the model response into a safe, scope-aware edit proposal.
 */
@Component
public class AiResponseParser {

    private static final Set<String> ACTIONS = Set.of("replace_selection", "replace_document", "none");

    private final ObjectMapper objectMapper;

    public AiResponseParser() {
        this(new ObjectMapper());
    }

    AiResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedAiResponse parse(ModelGenerationResult generation, String scope) {
        if (generation == null) {
            return fallback("");
        }
        if (generation.output() != null) {
            try {
                JsonNode outputNode = objectMapper.valueToTree(generation.output());
                if (outputNode != null && outputNode.isObject()) {
                    return parseNode(outputNode, scope);
                }
            } catch (IllegalArgumentException ignored) {
                // Fall through to the text response below.
            }
        }
        return parse(generation.text(), scope);
    }

    public ParsedAiResponse parse(String raw, String scope) {
        String normalizedScope = normalizeScope(scope);
        String trimmed = raw == null ? "" : raw.trim();
        JsonNode node = tryParseJson(trimmed);
        if (node == null) {
            return fallback(stripOuterFence(trimmed));
        }
        return parseNode(node, normalizedScope);
    }

    private ParsedAiResponse parseNode(JsonNode node, String scope) {
        String normalizedScope = normalizeScope(scope);
        String reply = textValue(node, "reply");
        String summary = textValue(node, "summary");
        String action = textValue(node, "action").toLowerCase(Locale.ROOT);
        String replacementHtml = stripOuterFence(textValue(node, "replacementHtml"));
        replacementHtml = HtmlSanitizer.sanitize(replacementHtml, "document".equals(normalizedScope));

        if (!ACTIONS.contains(action)) {
            action = "none";
        }
        if ("selection".equals(normalizedScope) && "replace_document".equals(action)) {
            action = "none";
            replacementHtml = "";
        }
        if ("document".equals(normalizedScope) && "replace_selection".equals(action)) {
            action = "none";
            replacementHtml = "";
        }
        if ("none".equals(action)) {
            replacementHtml = "";
        }
        if (!"none".equals(action) && !HtmlSanitizer.hasVisibleContent(replacementHtml)) {
            action = "none";
            replacementHtml = "";
            if (!StringUtils.hasText(reply)) {
                reply = "AI 沒有回傳可套用的修改，請再試一次。";
            }
        }

        if (!StringUtils.hasText(reply)) {
            reply = "none".equals(action) ? "AI 已完成回覆。" : "已產生修改建議，請確認後套用。";
        }
        if (!StringUtils.hasText(summary) && !"none".equals(action)) {
            summary = "已產生修改建議。";
        }
        return new ParsedAiResponse(reply.trim(), action, replacementHtml, summary.trim());
    }

    private static ParsedAiResponse fallback(String reply) {
        return new ParsedAiResponse(
            StringUtils.hasText(reply) ? reply.trim() : "AI 已完成回覆。",
            "none",
            "",
            ""
        );
    }

    private JsonNode tryParseJson(String raw) {
        String candidate = stripOuterFence(raw);
        int start = candidate.indexOf('{');
        int end = candidate.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        String json = candidate.substring(start, end + 1);
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isObject() ? node : null;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private static String normalizeScope(String scope) {
        return "selection".equalsIgnoreCase(scope) ? "selection" : "document";
    }

    private static String textValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        if (value.isArray()) {
            StringBuilder builder = new StringBuilder();
            value.forEach(item -> builder.append(item.asText("")));
            return builder.toString();
        }
        return value.asText("");
    }

    private static String stripOuterFence(String value) {
        if (value == null) {
            return "";
        }
        String result = value.trim();
        if (result.startsWith("```")) {
            result = result.replaceFirst("(?is)^```(?:json|html)?\\s*", "");
            result = result.replaceFirst("(?is)\\s*```$", "");
        }
        return result.trim();
    }
}


