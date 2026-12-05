package com.terraformersmc.modmenu.api;

/** Nur zum Kompilieren - die echte Klasse kommt von Mod Menu. Wird NICHT in die Jar gepackt. */
public interface ModMenuApi {
    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> null;
    }
}
