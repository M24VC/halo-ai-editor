package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.aifoundation.AiModelService;
import run.halo.aifoundation.exception.ModelNotFoundException;
import run.halo.aifoundation.exception.UnsupportedModelCapabilityException;
import run.halo.aifoundation.image.GenerateImageRequest;
import run.halo.aifoundation.image.GenerateImageResult;
import run.halo.aifoundation.image.ImageGenerationModel;
import run.halo.aifoundation.image.ImageGenerationWarning;
import run.halo.aifoundation.image.ImageResponseFormat;
import run.halo.aifoundation.media.GeneratedFile;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.haloai.config.CoverSettings;

class AiFoundationImageModelClientTest {

    private ExtensionGetter extensionGetter;
    private AiModelService aiModelService;
    private ImageGenerationModel imageModel;
    private AiFoundationImageModelClient client;

    @BeforeEach
    void setUp() {
        extensionGetter = mock(ExtensionGetter.class);
        aiModelService = mock(AiModelService.class);
        imageModel = mock(ImageGenerationModel.class);
        client = new AiFoundationImageModelClient(extensionGetter);
    }

    @Test
    void generatesImageWithProviderNeutralSettings() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.imageGenerationModel("cover-model"))
            .thenReturn(Mono.just(imageModel));
        when(imageModel.generateImage(any(GenerateImageRequest.class)))
            .thenReturn(Mono.just(GenerateImageResult.builder()
                .images(List.of(GeneratedFile.base64(
                    Base64.getEncoder().encodeToString(new byte[] {1, 2, 3}),
                    "image/png"
                )))
                .warnings(List.of(ImageGenerationWarning.builder()
                    .code("size-unsupported")
                    .message("size unsupported")
                    .build()))
                .build()));

        CoverSettings settings = CoverSettings.defaults();
        settings.setModelName("cover-model");
        settings.setTimeoutSeconds(120);

        ImageGenerationResult result = client
            .generateImage(settings.normalized(), "A calm cover", "robot mascot, shield icon", "16:9")
            .block(Duration.ofSeconds(5));

        assertNotNull(result);
        assertEquals("AQID", result.base64());
        assertEquals("image/png", result.mediaType());
        assertTrue(result.filename().endsWith(".png"));
        assertEquals("cover-model", result.modelLabel());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().getFirst().contains("圖片比例"));

        ArgumentCaptor<GenerateImageRequest> captor = ArgumentCaptor.forClass(GenerateImageRequest.class);
        verify(imageModel).generateImage(captor.capture());
        GenerateImageRequest request = captor.getValue();
        assertEquals("A calm cover", request.getPrompt());
        assertEquals(1, request.getN());
        assertEquals("16:9", request.getAspectRatio());
        assertEquals(ImageResponseFormat.BASE64, request.getResponseFormat());
        assertEquals(1, request.getMaxRetries());
        assertEquals(120L, request.getTimeouts().getTotalTimeout().getSeconds());
        assertTrue(request.getNegativePrompt().contains("watermark"));
        assertTrue(request.getNegativePrompt().contains("robot mascot"));
        assertTrue(request.getNegativePrompt().contains("shield icon"));
    }

    @Test
    void acceptsUrlBackedGeneratedImagesOnlyAfterSecureDownload() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.imageGenerationModel(null)).thenReturn(Mono.just(imageModel));
        when(imageModel.generateImage(any(GenerateImageRequest.class)))
            .thenReturn(Mono.just(GenerateImageResult.builder()
                .images(List.of(GeneratedFile.url("file:///etc/passwd", "image/webp")))
                .build()));

        StepVerifier.create(client.generateImage(
                CoverSettings.defaults().normalized(), "A cover", "", "4:3"))
            .expectErrorSatisfies(error -> {
                assertInstanceOf(AiProviderException.class, error);
                assertTrue(error.getMessage().contains("網址"));
            })
            .verify(Duration.ofSeconds(5));
    }

    @Test
    void stripsDataUrlPrefixFromBase64Images() {
        String encoded = Base64.getEncoder().encodeToString(new byte[] {9, 8, 7});
        GeneratedFile file = GeneratedFile.base64("data:image/png;base64," + encoded, "image/png");

        ImageGenerationResult result = AiFoundationImageModelClient.normalizeResult(
            GenerateImageResult.builder().images(List.of(file)).build(),
            "cover-model"
        );

        assertEquals(encoded, result.base64());
        assertEquals(null, result.url());
    }

    @Test
    void rejectsNonImageGeneratedFiles() {
        GeneratedFile file = GeneratedFile.base64("AQID", "application/pdf");

        AiProviderException error = assertThrows(AiProviderException.class,
            () -> AiFoundationImageModelClient.normalizeResult(
                GenerateImageResult.builder().images(List.of(file)).build(),
                "cover-model"
            ));
        assertTrue(error.getMessage().contains("圖片格式"));
    }

    @Test
    void checkUsesDefaultImageModelLabelWhenModelNameIsBlank() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.imageGenerationModel(null)).thenReturn(Mono.just(imageModel));

        AiModelAvailability availability = client.check(CoverSettings.defaults()).block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertTrue(availability.available());
        assertEquals("AI Foundation 預設圖片模型", availability.modelLabel());
        assertEquals("", availability.reason());
    }

    @Test
    void checkReportsMissingImageModelReason() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.imageGenerationModel("missing"))
            .thenReturn(Mono.error(new ModelNotFoundException("missing")));

        CoverSettings settings = CoverSettings.defaults();
        settings.setModelName("missing");
        AiModelAvailability availability = client.check(settings.normalized()).block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertFalse(availability.available());
        assertTrue(availability.reason().contains("找不到"));
    }

    @Test
    void mapsUnsupportedTextToImageCapabilityToFriendlyError() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.imageGenerationModel("cover-model"))
            .thenReturn(Mono.just(imageModel));
        when(imageModel.generateImage(any(GenerateImageRequest.class)))
            .thenReturn(Mono.error(new UnsupportedModelCapabilityException(
                "cover-model", "provider", "openai",
                "imageGeneration.textToImage", true, null
            )));

        CoverSettings settings = CoverSettings.defaults();
        settings.setModelName("cover-model");

        StepVerifier.create(client.generateImage(settings.normalized(), "prompt", "", "16:9"))
            .expectErrorSatisfies(error -> {
                InvalidRequestException requestError = assertInstanceOf(InvalidRequestException.class, error);
                assertTrue(requestError.getMessage().contains("文字生成圖片"));
            })
            .verify(Duration.ofSeconds(5));
    }
}

