package org.camelia.studio.kiss.shot.acerola.utils;

import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;

import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Textes traduits, lus dans {@code i18n/messages_<langue>.properties}. Les paramètres suivent
 * {@link String#format} : un {@code %} littéral s'écrit {@code %%} dans un texte qui en reçoit.
 */
public final class Messages {
    private static final String BUNDLE = "i18n.messages";
    // Sans repli, une langue absente échoue au lieu de prendre celle de la machine.
    private static final ResourceBundle.Control NO_FALLBACK =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private Messages() {
    }

    public static String get(ServerLocale locale, String key, Object... arguments) {
        String text = bundle(locale).getString(key);
        return arguments.length == 0 ? text : String.format(text, arguments);
    }

    static ResourceBundle bundle(ServerLocale locale) {
        return ResourceBundle.getBundle(BUNDLE, Locale.of(locale.code()), NO_FALLBACK);
    }
}
