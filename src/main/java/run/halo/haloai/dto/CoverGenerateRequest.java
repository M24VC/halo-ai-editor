package run.halo.haloai.dto;

import lombok.Data;

/**
 * Request for generating a cover image from the current article context.
 */
@Data
public class CoverGenerateRequest {

    private String instruction;
    private String title;
    private String excerpt;
    private String locale;
    private String style;
    private String aspectRatio;
}
