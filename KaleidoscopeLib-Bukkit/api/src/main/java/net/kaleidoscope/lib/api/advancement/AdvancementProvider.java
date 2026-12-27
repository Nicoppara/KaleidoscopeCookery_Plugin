package net.kaleidoscope.lib.api.advancement;
import net.kaleidoscope.lib.api.ModuleContext;
/** Optional integration SPI, loaded only by Lib. */
public interface AdvancementProvider { AdvancementService bind(ModuleContext module); }
