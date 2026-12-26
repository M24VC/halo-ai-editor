package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import run.halo.haloai.config.AiSettings;
import run.halo.haloai.config.AiSettingsService;
import run.halo.haloai.config.CoverSettings;
import run.halo.haloai.dto.CoverGenerateRequest;
import run.halo.haloai.dto.CoverGenerationResponse;

class CoverImageServiceTest {

    @Test
    void validatesNormalizesAndGeneratesCoverImage() {
        AiSettingsService settingsService = mock(AiSettingsService.class);
        ImageGenerationClient imageClient = mock(ImageGenerationClient.class);
        CoverImageService service = new CoverImageService(
            settingsService, imageClient, new CoverPromptBuilder()
        );
        AiSettings settings = AiSettings.defaults();
        when(settingsService.fetch()).thenReturn(Mono.just(settings));
        when(imageClient.generateImage(any(CoverSettings.class), anyString(), anyString(), eq("16:9")))
            .thenReturn(Mono.just(new ImageGenerationResult(
                "AQID", null, "image/png", "cover.png", "cover-model", List.of()
            )));

        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setInstruction("  請畫出安靜的晨間咖啡館  ");
        request.setTitle("  慢慢喝一杯咖啡  ");
        request.setExcerpt("  文章摘要  ");
        request.setStyle("unknown-style");
        request.setAspectRatio("");

        CoverGenerationResponse response = service.generate(request).block(Duration.ofSeconds(5));

        assertNotNull(response);
        assertEquals("請畫出安靜的晨間咖啡館", request.getInstruction());
        assertEquals("auto", request.getStyle());
        assertEquals("16:9", request.getAspectRatio());
        assertEquals("cover-model", response.model());
        assertEquals("image/png", response.mediaType());
        assertEquals("AQID", response.base64());
        assertEquals("auto", response.style());
        assertEquals("16:9", response.aspectRatio());
        assertTrue(response.prompt().contains("慢慢喝一杯咖啡"));
        assertTrue(response.prompt().contains("安靜的晨間咖啡館"));
        assertTrue(response.prompt().contains("Do not include any text"));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> negativePromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(imageClient).generateImage(
            any(CoverSettings.class), promptCaptor.capture(), negativePromptCaptor.capture(), eq("16:9"));
        assertEquals(response.prompt(), promptCaptor.getValue());
        assertTrue(negativePromptCaptor.getValue().contains("robot mascot"));
        assertTrue(negativePromptCaptor.getValue().contains("shield icon"));
    }

    @Test
    void rejectsEmptyContextAndInstruction() {
        CoverSettings cover = CoverSettings.defaults().normalized();
        CoverGenerateRequest request = new CoverGenerateRequest();

        InvalidRequestException error = assertThrows(InvalidRequestException.class,
            () -> CoverImageService.validateAndNormalize(request, cover));
        assertTrue(error.getMessage().contains("沒有標題或內容"));
    }

    @Test
    void rejectsDisabledCoverGeneration() {
        CoverSettings cover = CoverSettings.defaults();
        cover.setEnabled(false);
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setInstruction("畫一張封面");

        InvalidRequestException error = assertThrows(InvalidRequestException.class,
            () -> CoverImageService.validateAndNormalize(request, cover.normalized()));
        assertTrue(error.getMessage().contains("停用"));
    }

    @Test
    void checkReportsDisabledCoverWithoutCallingImageClient() {
        ImageGenerationClient imageClient = mock(ImageGenerationClient.class);
        CoverImageService service = new CoverImageService(
            mock(AiSettingsService.class), imageClient, new CoverPromptBuilder()
        );
        CoverSettings cover = CoverSettings.defaults();
        cover.setEnabled(false);

        AiModelAvailability availability = service.check(cover.normalized()).block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertTrue(!availability.available());
        assertTrue(availability.reason().contains("停用"));
        verify(imageClient, never()).check(any());
    }

    @Test
    void checkDelegatesToImageClientWhenEnabled() {
        ImageGenerationClient imageClient = mock(ImageGenerationClient.class);
        CoverImageService service = new CoverImageService(
            mock(AiSettingsService.class), imageClient, new CoverPromptBuilder()
        );
        CoverSettings cover = CoverSettings.defaults().normalized();
        when(imageClient.check(cover)).thenReturn(Mono.just(
            new AiModelAvailability(true, "cover-model", "")
        ));

        AiModelAvailability availability = service.check(cover).block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertTrue(availability.available());
        assertEquals("cover-model", availability.modelLabel());
    }
}
