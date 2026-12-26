package run.halo.haloai.endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.function.server.HandlerStrategies;
import org.springframework.web.reactive.function.server.ServerRequest;
import reactor.test.StepVerifier;
import run.halo.haloai.service.AiAssistantService;
import run.halo.haloai.service.CoverImageService;

class AssistantEndpointTest {

    private final AssistantEndpoint endpoint = new AssistantEndpoint(
        (AiAssistantService) null,
        (CoverImageService) null
    );

    @Test
    void registersConsoleApiGroupAndVersion() {
        var groupVersion = endpoint.groupVersion();
        assertEquals("console.api.halo-ai-editor.halo.run", groupVersion.group());
        assertEquals("v1alpha1", groupVersion.version());
    }

    @Test
    void statusRouteMatches() {
        ServerRequest request = request(HttpMethod.GET, "/assistant/-/status");
        StepVerifier.create(endpoint.endpoint().route(request))
            .assertNext(handler -> assertNotNull(handler))
            .verifyComplete();
    }

    @Test
    void chatRouteMatches() {
        ServerRequest request = request(HttpMethod.POST, "/assistant/-/chat");
        StepVerifier.create(endpoint.endpoint().route(request))
            .assertNext(handler -> assertNotNull(handler))
            .verifyComplete();
    }

    @Test
    void streamRouteMatches() {
        ServerRequest request = request(HttpMethod.POST, "/assistant/-/stream");
        StepVerifier.create(endpoint.endpoint().route(request))
            .assertNext(handler -> assertNotNull(handler))
            .verifyComplete();
    }

    @Test
    void coverRouteMatches() {
        ServerRequest request = request(HttpMethod.POST, "/cover/-/generate");
        StepVerifier.create(endpoint.endpoint().route(request))
            .assertNext(handler -> assertNotNull(handler))
            .verifyComplete();
    }

    private static ServerRequest request(HttpMethod method, String path) {
        MockServerHttpRequest request = MockServerHttpRequest.method(method, path).build();
        return ServerRequest.create(MockServerWebExchange.from(request), HandlerStrategies.withDefaults().messageReaders());
    }
}

