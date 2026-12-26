package run.halo.haloai.service;

import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import run.halo.haloai.config.BehaviorSettings;
import run.halo.haloai.dto.AssistantChatRequest;
import run.halo.haloai.dto.ChatTurn;

/**
 * Builds the system and user prompts sent to the AI provider.
 */
@Component
public class AiPromptBuilder {

    private static final String DEFAULT_PERSONA = """
        你是「Halo AI 編輯助手」，一位嚴謹、熟悉繁體中文與多語言的資深編輯與內容策略師。
        你的任務是依照使用者的自然語言指示，修改 Halo 部落格文章，或回答與文章內容有關的問題。
        你重視原意、事實正確性、可讀性、段落節奏與 SEO 友善的結構，但不會為了關鍵字而犧牲文筆。
        """;

    private static final String OUTPUT_CONTRACT = """
        【輸出欄位語意（由 AI Foundation 的結構化輸出 Schema 驗證）】
        1. reply：給使用者的簡短說明。只提問時說明觀察與建議；要求修改時說明已完成什麼。
        2. action：只能是 none、replace_selection 或 replace_document。
           - 只是提問、分析、評論、提供建議或閒聊時，action 必須是 none。
           - 使用者明確要求修改、改寫、潤飾、精簡、擴充、翻譯、修正或重整內容時，才使用替換動作。
           - selection 範圍只能使用 replace_selection；document 範圍只能使用 replace_document。
        3. replacementHtml：action 為替換時要寫入 Halo 富文本編輯器的完整 HTML；action 為 none 時必須是空字串。
        4. summary：簡短變更摘要；沒有修改時可為空字串。
        5. 不要捏造不存在的引用、數據、人物或圖片 URL；保留原文中的事實、專有名詞、連結與媒體語法。
        6. replacementHtml 不得包含 html、head、body、script、style、iframe、object、embed、form、input、button 或事件屬性（例如 onclick）。
        7. 保留 Halo 富文本編輯器支援的標籤，例如 p、h1-h4、strong、em、u、s、code、pre、blockquote、ul、ol、li、a、img、figure、table、thead、tbody、tr、th、td、hr、br 等；不要輸出 Markdown。
        8. 不要使用「…（以下省略）」或「同上」之類的省略寫法；需要替換時要給出完整可用的內容。
        """;
    public String systemPrompt(BehaviorSettings behavior) {
        String customPrompt = behavior == null ? "" : behavior.getSystemPrompt();
        String persona = StringUtils.hasText(customPrompt) ? customPrompt.trim() : DEFAULT_PERSONA;
        return persona + "\n\n" + OUTPUT_CONTRACT;
    }

    public String streamDocumentSystemPrompt(BehaviorSettings behavior) {
        String customPrompt = behavior == null ? "" : behavior.getSystemPrompt();
        String persona = StringUtils.hasText(customPrompt) ? customPrompt.trim() : DEFAULT_PERSONA;
        return persona + """

            【即時寫入模式】
            你現在要直接撰寫 Halo 富文本編輯器的文章主體 HTML，讓使用者可以邊生成邊看到內容。
            - 只輸出可直接放入編輯器的完整 HTML 片段，不要輸出 JSON、Markdown 程式碼圍欄、解釋、前言或結語。
            - 使用 p、h2、h3、h4、strong、em、ul、ol、li、blockquote、a、img、figure、table、hr、br 等 Halo 富文本支援的標籤。
            - 不要輸出 html、head、body、script、style、iframe、object、embed、form、input、button 或事件屬性。
            - 文章要有清楚標題層次、段落節奏與完整內容；不要使用「以下省略」或只給大綱。
            - 不要捏造不存在的引用、數據、人物或圖片 URL；保留使用者提供的事實、專有名詞與連結。
            - 若使用者要求撰寫爭議、評論或個人經驗，使用可查證且克制的表述，不把未證實的指控寫成客觀事實。
            """;
    }

    public String streamSelectionSystemPrompt(BehaviorSettings behavior) {
        String customPrompt = behavior == null ? "" : behavior.getSystemPrompt();
        String persona = StringUtils.hasText(customPrompt) ? customPrompt.trim() : DEFAULT_PERSONA;
        return persona + """

            【即時改寫選取範圍模式】
            你現在只會改寫使用者選取的文章片段，讓使用者可以邊生成邊看到修改。
            - 只輸出可直接放回選取範圍的 HTML 片段，不要輸出 JSON、Markdown 程式碼圍欄、解釋、前言或結語。
            - 不要修改或重述選取範圍以外的內容。
            - 使用 strong、em、a、code、br 等行內標籤；若選取範圍是完整區塊，才使用 p、h2、h3、ul、ol、li、blockquote。
            - 不要輸出 html、head、body、script、style、iframe、object、embed、form、input、button 或事件屬性。
            - 不要捏造不存在的引用、數據、人物或圖片 URL；保留原文中的事實、專有名詞與連結。
            """;
    }

    public String streamSelectionUserPrompt(AssistantChatRequest request, BehaviorSettings behavior) {
        StringBuilder prompt = new StringBuilder(4096);
        prompt.append("【介面語言】").append(truncate(safe(request.getLocale()), 20)).append('\n');
        prompt.append("【文章標題】").append(truncate(safe(request.getTitle()), 200)).append("\n\n");
        prompt.append("【編輯範圍】selection（只允許修改使用者選取的內容）\n");
        String selectionKind = "inline".equalsIgnoreCase(request.getSelectionKind()) ? "inline" : "blocks";
        prompt.append("【選取範圍型態】").append(selectionKind).append('\n');
        if (StringUtils.hasText(request.getSelectionHtml())) {
            prompt.append("【選取內容 HTML】\n").append(request.getSelectionHtml().trim()).append("\n\n");
        }
        if (StringUtils.hasText(request.getSelectionText())) {
            prompt.append("【選取內容純文字】\n").append(request.getSelectionText().trim()).append("\n\n");
        }
        if (StringUtils.hasText(request.getDocumentContext())) {
            prompt.append("【文章上下文（僅供理解，不可直接改寫全文）】\n")
                .append(truncate(request.getDocumentContext().trim(), 4000))
                .append("\n\n");
        }
        if ("inline".equals(selectionKind)) {
            prompt.append("【輸出要求】只輸出可直接放回同一段落內的行內 HTML 片段，不要加最外層 <p>。\n\n");
        } else {
            prompt.append("【輸出要求】只輸出可完整取代所選區塊的 HTML 片段。\n\n");
        }
        appendHistory(prompt, request.getHistory());
        prompt.append("【本次指示】\n").append(safe(request.getInstruction()).trim()).append("\n\n");
        prompt.append("請直接輸出修改後的選取範圍 HTML，第一個字元與最後一個字元都必須是 HTML 標籤。");
        return prompt.toString();
    }
    public String streamDocumentUserPrompt(AssistantChatRequest request, BehaviorSettings behavior) {
        StringBuilder prompt = new StringBuilder(4096);
        prompt.append("【介面語言】").append(truncate(safe(request.getLocale()), 20)).append('\n');
        prompt.append("【文章標題】").append(truncate(safe(request.getTitle()), 200)).append("\n\n");

        String documentHtml = safe(request.getDocumentHtml()).trim();
        if (!HtmlSanitizer.hasVisibleContent(documentHtml)) {
            prompt.append("【目前文章】文章目前是空白的，請從頭撰寫一篇完整文章。\n\n");
        } else {
            prompt.append("【目前文章 HTML】\n").append(documentHtml).append("\n\n");
            prompt.append("【工作方式】依照本次指示改寫或補寫目前文章，完成後輸出整篇文章主體 HTML。\n\n");
        }

        appendHistory(prompt, request.getHistory());
        prompt.append("【本次指示】\n").append(safe(request.getInstruction()).trim()).append("\n\n");
        prompt.append("請直接輸出最終文章主體 HTML。第一個字元必須是 HTML 標籤，最後一個字元也必須是 HTML 標籤。");
        return prompt.toString();
    }
    public String userPrompt(AssistantChatRequest request, BehaviorSettings behavior) {
        String scope = "selection".equalsIgnoreCase(request.getScope()) ? "selection" : "document";
        StringBuilder prompt = new StringBuilder(4096);

        prompt.append("【介面語言】").append(truncate(safe(request.getLocale()), 20)).append('\n');
        prompt.append("【文章標題】").append(truncate(safe(request.getTitle()), 200)).append("\n\n");

        if ("selection".equals(scope)) {
            String selectionKind = "inline".equalsIgnoreCase(request.getSelectionKind()) ? "inline" : "blocks";
            prompt.append("【編輯範圍】selection（只允許修改使用者選取的內容，不得直接改寫全文）\n");
            prompt.append("【選取範圍型態】").append(selectionKind).append('\n');
            if (StringUtils.hasText(request.getSelectionHtml())) {
                prompt.append("【選取內容 HTML】\n").append(request.getSelectionHtml().trim()).append("\n\n");
            }
            if (StringUtils.hasText(request.getSelectionText())) {
                prompt.append("【選取內容純文字】\n").append(request.getSelectionText().trim()).append("\n\n");
            }
            if (StringUtils.hasText(request.getDocumentContext())) {
                prompt.append("【文章上下文（僅供理解，不可直接改寫全文）】\n")
                    .append(truncate(request.getDocumentContext().trim(), 4000))
                    .append("\n\n");
            }
            if ("inline".equals(selectionKind)) {
                prompt.append("【selection 輸出要求】replacementHtml 必須是可直接放回同一段落內的行內 HTML 片段，不要加最外層 <p>。\n\n");
            } else {
                prompt.append("【selection 輸出要求】replacementHtml 必須是可完整取代所選區塊的 HTML 片段。\n\n");
            }
        } else {
            prompt.append("【編輯範圍】document（可修改整篇文章）\n");
            prompt.append("【文章全文 HTML】\n").append(safe(request.getDocumentHtml()).trim()).append("\n\n");
            prompt.append("【document 輸出要求】action 只能是 replace_document 或 none；replace_document 時 replacementHtml 必須是完整文章主體 HTML，不得包含 html/head/body 包裝。\n\n");
        }

        appendHistory(prompt, request.getHistory());

        prompt.append("【本次指示】\n").append(safe(request.getInstruction()).trim()).append("\n\n");
        prompt.append("請依照系統指示與結構化輸出 Schema 判斷是否需要修改；需要修改時給出完整替換內容，否則 action 使用 none。");
        return prompt.toString();
    }

    private static void appendHistory(StringBuilder prompt, List<ChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return;
        }
        int start = Math.max(0, history.size() - 8);
        prompt.append("【最近對話】\n");
        for (int index = start; index < history.size(); index++) {
            ChatTurn turn = history.get(index);
            if (turn == null || !StringUtils.hasText(turn.getContent())) {
                continue;
            }
            String role = "assistant".equalsIgnoreCase(turn.getRole()) ? "助理" : "使用者";
            prompt.append(role).append("：")
                .append(truncate(turn.getContent().trim(), 1500))
                .append('\n');
        }
        prompt.append('\n');
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int maxCodePoints) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int codePoints = value.codePointCount(0, value.length());
        if (codePoints <= maxCodePoints) {
            return value;
        }
        int endIndex = value.offsetByCodePoints(0, maxCodePoints);
        return value.substring(0, endIndex) + "…";
    }
}



