package net.kinggregv.aicontrol.client.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.kinggregv.aicontrol.client.gui.NodeEditorScreen;

/** The settings button for AI Control in Mod Menu's mod list: opens the node editor. Only loaded when Mod Menu is installed. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return NodeEditorScreen::new;
	}
}
