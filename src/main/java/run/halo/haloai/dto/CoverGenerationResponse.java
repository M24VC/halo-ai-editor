package run.halo.haloai.dto;

import java.util.List;

/**
 * Generated cover image data. Exactly one of {@code base64} or {@code url} is populated.
 */
public record CoverGenerationResponse(
    String model,
    String mediaType,
    String filename,
    String base64,
    String url,
    String prompt,
    String style,
    String aspectRatio,
    List<String> warnings
) {
}
