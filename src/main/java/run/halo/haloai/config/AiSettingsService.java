package run.halo.haloai.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;

/**
 * Loads and normalizes plugin settings from the Halo ConfigMap.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiSettingsService {

    static final String AI_GROUP = "ai";
    static final String BEHAVIOR_GROUP = "behavior";
    static final String COVER_GROUP = "cover";

    private final ReactiveSettingFetcher settingFetcher;

    public Mono<AiSettings> fetch() {
        return Mono.zip(aiModelSettings(), behaviorSettings(), coverSettings())
            .map(tuple -> new AiSettings(tuple.getT1(), tuple.getT2(), tuple.getT3()));
    }

    Mono<AiModelSettings> aiModelSettings() {
        return settingFetcher.fetch(AI_GROUP, AiModelSettings.class)
            .defaultIfEmpty(AiModelSettings.defaults())
            .map(AiModelSettings::normalized)
            .onErrorResume(error -> {
                log.warn("Failed to load AI Foundation model settings; using defaults.", error);
                return Mono.just(AiModelSettings.defaults().normalized());
            });
    }

    Mono<BehaviorSettings> behaviorSettings() {
        return settingFetcher.fetch(BEHAVIOR_GROUP, BehaviorSettings.class)
            .defaultIfEmpty(BehaviorSettings.defaults())
            .map(BehaviorSettings::normalized)
            .onErrorResume(error -> {
                log.warn("Failed to load AI behavior settings; using defaults.", error);
                return Mono.just(BehaviorSettings.defaults().normalized());
            });
    }

    Mono<CoverSettings> coverSettings() {
        return settingFetcher.fetch(COVER_GROUP, CoverSettings.class)
            .defaultIfEmpty(CoverSettings.defaults())
            .map(CoverSettings::normalized)
            .onErrorResume(error -> {
                log.warn("Failed to load cover image settings; using defaults.", error);
                return Mono.just(CoverSettings.defaults().normalized());
            });
    }
}
