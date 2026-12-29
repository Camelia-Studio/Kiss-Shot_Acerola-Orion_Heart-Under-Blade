package org.camelia.studio.kiss.shot.acerola.utils;

import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;

/**
 * Refus destiné à un utilisateur : il porte une clé de texte, traduite au moment de répondre.
 * {@link #getMessage()} reste en français pour les journaux.
 */
public class LocalizedException extends IllegalArgumentException {
    private final String key;
    private final transient Object[] args;

    public LocalizedException(String key, Object... args) {
        super(Messages.get(ServerLocale.FRENCH, key, args));
        this.key = key;
        this.args = args.clone();
    }

    public String message(ServerLocale locale) {
        return Messages.get(locale, key, args);
    }
}
