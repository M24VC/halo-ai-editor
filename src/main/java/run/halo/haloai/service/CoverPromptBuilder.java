package run.halo.haloai.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import run.halo.haloai.config.CoverSettings;
import run.halo.haloai.dto.CoverGenerateRequest;

/**
 * Builds image-generation prompts from the current article context and author direction.
 *
 * <p>AI Foundation's image request has no provider-neutral "style" field, so the selected
 * visual style must be expressed clearly at the start of the positive prompt. The author's
 * direction and the selected style take precedence over the article topic. Style-specific
 * exclusions go into the negative prompt so unwanted subjects are not mentioned in the
 * positive prompt, where image models could accidentally pick them up.
 */
@Component
public class CoverPromptBuilder {

    private static final int MAX_INSTRUCTION_CHARS = 500;
    private static final int MAX_EXCERPT_CHARS = 800;

    public CoverPrompt build(CoverGenerateRequest request, String style, String aspectRatio) {
        String normalizedStyle = CoverSettings.normalizeStyle(style);
        String normalizedAspectRatio = CoverSettings.normalizeAspectRatio(aspectRatio);
        StringBuilder prompt = new StringBuilder(2048);

        prompt.append(styleOpening(normalizedStyle)).append("\n\n");
        prompt.append("SELECTED VISUAL STYLE — ")
            .append(normalizedStyle)
            .append(" (this must be unmistakable in the final image):\n")
            .append(styleDescription(normalizedStyle))
            .append("\n\n");

        prompt.append("AUTHOR'S CREATIVE DIRECTION — highest priority for subject and mood:\n");
        if (StringUtils.hasText(request.getInstruction())) {
            prompt.append(truncate(request.getInstruction().trim(), MAX_INSTRUCTION_CHARS))
                .append("\n\n");
        } else {
            prompt.append("Invent one specific, unexpected scene that captures the article's central idea; avoid generic symbols and icon collages.\n\n");
        }

        prompt.append("ARTICLE TOPIC — use only as subject reference; do not let it change the selected style:\n");
        if (StringUtils.hasText(request.getTitle())) {
            prompt.append("Title: \"")
                .append(truncate(request.getTitle().trim(), 200))
                .append("\"\n");
        }
        if (StringUtils.hasText(request.getExcerpt())) {
            prompt.append("Excerpt: ")
                .append(truncate(request.getExcerpt().trim(), MAX_EXCERPT_CHARS))
                .append("\n");
        }
        prompt.append("Aspect ratio: ").append(normalizedAspectRatio).append(" (")
            .append(aspectRatioDescription(normalizedAspectRatio)).append(").\n\n");

        prompt.append("COMPOSITION REQUIREMENTS:\n");
        prompt.append("- One cohesive image with one clear focal point and intentional visual hierarchy.\n");
        prompt.append("- Keep the main subject near the center so it works as a wide hero crop and a small thumbnail.\n");
        prompt.append("- Use lighting, texture, palette, and composition that clearly belong to the selected visual style.\n");
        prompt.append("- If the author's creative direction conflicts with the article topic, follow the author's direction.\n");
        prompt.append("- Do not include any text, letters, numbers, logos, signatures, or watermarks anywhere in the image.\n");
        prompt.append("- Avoid recognizable brands, celebrities, gore, hate, sexual content, and real political figures.\n");
        prompt.append("- Do not create a collage, screenshot, UI mockup, or frame with borders.\n");

        return new CoverPrompt(prompt.toString().trim(), negativePrompt(normalizedStyle));
    }

    private static String styleOpening(String style) {
        return switch (style) {
            case "editorial" ->
                "Create a contemporary editorial magazine cover image with a tactile, art-directed visual language.";
            case "minimal" ->
                "Create a minimalist fine-art cover image with generous negative space and a quiet, restrained mood.";
            case "illustration" ->
                "Create a hand-crafted editorial illustration for a magazine cover with visible ink, brush, or paper texture.";
            case "photography" ->
                "Create a realistic editorial photograph for a magazine cover, shot on 35mm or medium-format film with natural available light.";
            case "tech" ->
                "Create a refined modern technology editorial cover image with clean light and precise, conceptual geometry.";
            default ->
                "Create an original editorial cover image in a specific contemporary visual language chosen to fit the article's actual subject.";
        };
    }

    private static String styleDescription(String style) {
        return switch (style) {
            case "editorial" ->
                "Art-directed magazine aesthetic with tactile paper or paint texture, a sophisticated muted palette, asymmetrical composition, layered depth, subtle grain, and one strong focal subject. Think literary or design magazine cover art.";
            case "minimal" ->
                "High-end minimalist still life or conceptual scene with generous negative space, two or three restrained colors, simple organic or geometric forms, soft directional studio light, clean edges, and an uncluttered composition.";
            case "illustration" ->
                "Hand-crafted 2D editorial illustration with visible ink, gouache, brush, or paper texture; stylized organic shapes; a limited print-like palette; deliberate line quality; and a narrative, human mood.";
            case "photography" ->
                "Realistic editorial photography in an authentic environment with natural available light, shallow depth of field, candid human-scale detail, subtle film grain, true-to-life color, and photographic realism.";
            case "tech" ->
                "Refined modern technology editorial concept with clean light, precise geometry, subtle abstract digital elements, a sophisticated restrained palette, and a conceptual technology metaphor; high-end design magazine aesthetic.";
            default ->
                "Choose one specific visual language that fits the article's actual subject—editorial art, minimal still life, hand-crafted illustration, or realistic photography—and commit to it fully. Make a specific scene with a clear medium, lighting, palette, and focal subject; avoid generic symbols and icon collages.";
        };
    }

    private static String negativePrompt(String style) {
        String genericTechDefaults =
            "generic blue neon technology illustration, glowing circuit board, robot mascot, shield icon, "
                + "checklist icon, floating laptop UI, corporate icon collage, glossy 3D clip-art";
        return switch (style) {
            case "tech" ->
                "cluttered icon collage, cheap corporate clip-art, excessive neon glow, generic stock technology symbols, "
                    + "robot mascot, shield icon, checklist icon, floating laptop UI";
            case "photography" ->
                "digital illustration, 3D render, neon icons, robot mascot, shield icon, checklist icon, "
                    + "floating laptop UI, artificial UI overlay, corporate icon collage";
            case "illustration" ->
                "glossy 3D render, generic blue neon technology illustration, robot mascot, shield icon, "
                    + "checklist icon, floating laptop UI, corporate icon collage";
            case "minimal" ->
                "busy icon grid, neon glow, cluttered gradients, robot mascot, shield icon, checklist icon, "
                    + "floating laptop UI, corporate icon collage";
            case "editorial" -> genericTechDefaults;
            default -> genericTechDefaults;
        };
    }

    private static String aspectRatioDescription(String aspectRatio) {
        return switch (aspectRatio == null ? "16:9" : aspectRatio) {
            case "4:3" -> "classic landscape";
            case "1:1" -> "square";
            case "3:4" -> "portrait";
            case "21:9" -> "ultra-wide landscape";
            default -> "wide landscape";
        };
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