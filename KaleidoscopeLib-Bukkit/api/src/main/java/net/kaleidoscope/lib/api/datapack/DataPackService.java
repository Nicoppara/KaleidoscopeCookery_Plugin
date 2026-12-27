package net.kaleidoscope.lib.api.datapack;

import java.util.concurrent.CompletionStage;

/** Native tags and advancements. Call during preparation; new or changed packs need a restart on Folia. */
public interface DataPackService {
    CompletionStage<Void> install(String bundledZipResource);
}
