package run.halo.haloai.dto;

import lombok.Data;

/**
 * One previous chat turn supplied by the editor sidebar.
 */
@Data
public class ChatTurn {
    private String role;
    private String content;
}
