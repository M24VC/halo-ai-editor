package run.halo.haloai.dto;

import java.util.List;
import lombok.Data;

/**
 * Request from the editor sidebar to the server-side AI proxy.
 */
@Data
public class AssistantChatRequest {
    private String instruction;
    private String scope;
    private String title;
    private String documentHtml;
    private String documentContext;
    private String selectionText;
    private String selectionHtml;
    private String selectionKind;
    private String locale;
    private List<ChatTurn> history;
}
