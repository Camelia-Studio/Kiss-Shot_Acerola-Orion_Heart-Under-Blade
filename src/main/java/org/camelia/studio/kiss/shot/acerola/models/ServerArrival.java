package org.camelia.studio.kiss.shot.acerola.models;

/**
 * Ce que l'API a constaté en enregistrant un serveur.
 */
public enum ServerArrival {
    /** Serveur inconnu jusque-là. */
    NEW,
    /** Le bot est réinvité après un départ : ses modules sont désactivés, ses réglages conservés. */
    RETURNED,
    /** Serveur déjà enregistré. */
    KNOWN
}
