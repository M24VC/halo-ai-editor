package run.halo.haloai.service;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.haloai.config.AiModelSettings;

/**
 * Plugin-owned boundary around Halo AI Foundation language model calls.
 */
public interface LanguageModelClient {

    Mono<ModelGenerationResult> generateText(AiModelSettings settings, String systemPrompt,
        String userPrompt, String scope);

    /**
     * Streams reasoning summaries and document HTML chunks. Used only for document scope;
     * selection edits keep the structured, review-before-apply flow.
     */
    Flux<LanguageStreamEvent> streamDocument(AiModelSettings settings, String systemPrompt,
        String userPrompt);

    Mono<AiModelAvailability> check(String modelName);
}