package run.halo.haloai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;

/**
 * Lifecycle entry point for the Halo AI Editor plugin.
 */
@Slf4j
@Component
public class HaloAiEditorPlugin extends BasePlugin {

    public HaloAiEditorPlugin(PluginContext pluginContext) {
        super(pluginContext);
    }

    @Override
    public void start() {
        log.info("Halo AI Editor plugin started.");
    }

    @Override
    public void stop() {
        log.info("Halo AI Editor plugin stopped.");
    }
}
