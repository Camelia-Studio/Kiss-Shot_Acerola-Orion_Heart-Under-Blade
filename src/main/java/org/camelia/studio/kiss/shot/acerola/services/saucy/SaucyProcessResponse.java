package org.camelia.studio.kiss.shot.acerola.services.saucy;

import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.List;

public record SaucyProcessResponse(
        String text,
        List<MessageEmbed> embeds,
        List<SaucyFileAttachment> files,
        boolean sensitive,
        Notice notice
) {
    public SaucyProcessResponse {
        embeds = List.copyOf(embeds);
        files = List.copyOf(files);
    }

    public SaucyProcessResponse(
            String text, List<MessageEmbed> embeds, List<SaucyFileAttachment> files, boolean sensitive) {
        this(text, embeds, files, sensitive, null);
    }

    /**
     * Explication à traduire dans la langue du serveur au moment de l'envoi ; {@code text} en porte la version
     * française, la langue n'étant pas connue des sites.
     */
    public record Notice(String key, List<Object> arguments) {
    }

    public boolean isEmpty() {
        return (text == null || text.isBlank()) && embeds.isEmpty() && files.isEmpty();
    }
}
