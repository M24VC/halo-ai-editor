package run.halo.haloai.service;

import java.util.List;
import run.halo.aifoundation.schema.JsonSchema;
import run.halo.aifoundation.schema.OutputSpec;

/**
 * Structured output contract enforced by AI Foundation and our response parser.
 */
public final class AiResponseSchema {

    private AiResponseSchema() {
    }

    public static OutputSpec outputSpec(String scope) {
        boolean selectionScope = "selection".equalsIgnoreCase(scope);
        List<String> actions = selectionScope
            ? List.of("none", "replace_selection")
            : List.of("none", "replace_document");
        String actionDescription = selectionScope
            ? "none 代表只回覆不修改；replace_selection 代表替換目前選取的內容。"
            : "none 代表只回覆不修改；replace_document 代表替換整篇文章。";

        JsonSchema schema = JsonSchema.object()
            .property("reply", JsonSchema.string()
                .description("給使用者的簡短說明；只提問時說明觀察與建議，要求修改時說明已完成什麼。"))
            .property("action", JsonSchema.enumeration(actions)
                .description(actionDescription))
            .property("replacementHtml", JsonSchema.string()
                .description("action 為 replace_* 時要寫入 Halo 富文本編輯器的 HTML；action 為 none 時必須是空字串。"))
            .property("summary", JsonSchema.string()
                .description("簡短變更摘要；沒有修改時可為空字串。"))
            .required("reply", "action", "replacementHtml", "summary")
            .build();
        return OutputSpec.object(schema);
    }
}

