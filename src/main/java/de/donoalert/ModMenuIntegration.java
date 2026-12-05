package de.donoalert;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Oeffnet das Einstellungs-Menue ueber den "Konfigurieren"-Knopf in Mod Menu. */
public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return DonoConfigScreen::new;
    }
}
