package org.camelia.studio.kiss.shot.acerola.services.events;

import java.util.Optional;

/**
 * Lieu des séances : un salon vocal ou de conférence, sinon un texte libre.
 *
 * @param location vide quand un salon est choisi
 */
public record EventVenue(Optional<String> channelId, String location) {
    /**
     * Le lieu demandé dans la commande remplace celui du serveur, quelle que soit sa nature.
     *
     * @throws IllegalArgumentException avec un message destiné à l'auteur de la commande
     */
    public static EventVenue choose(
            Optional<String> requestedChannelId,
            String requestedLocation,
            EventSeriesSettings settings
    ) {
        String location = requestedLocation.strip();
        if (requestedChannelId.isPresent() && !location.isEmpty()) {
            throw new IllegalArgumentException("Choisissez soit un salon, soit un lieu, pas les deux.");
        }
        if (requestedChannelId.isPresent()) {
            return new EventVenue(requestedChannelId, "");
        }
        if (!location.isEmpty()) {
            return new EventVenue(Optional.empty(), location);
        }
        if (settings.venueChannelId().isPresent()) {
            return new EventVenue(settings.venueChannelId(), "");
        }
        if (!settings.location().isBlank()) {
            return new EventVenue(Optional.empty(), settings.location());
        }
        throw new IllegalArgumentException(
                "Aucun lieu n'est réglé sur ce serveur : précisez `salon` ou `lieu` dans la commande.");
    }

    /**
     * Le lieu tel qu'il s'affiche dans un message Discord.
     */
    public String display() {
        return channelId.map(id -> "<#" + id + ">").orElse(location);
    }
}
