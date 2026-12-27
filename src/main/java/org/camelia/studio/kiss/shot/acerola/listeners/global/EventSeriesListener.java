package org.camelia.studio.kiss.shot.acerola.listeners.global;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import org.camelia.studio.kiss.shot.acerola.models.ModuleType;
import org.camelia.studio.kiss.shot.acerola.services.configuration.ModuleConfigurationService;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesDraft;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesDrafts;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesMessages;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesService;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesSettings;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;

/**
 * Boutons de l'aperçu de {@code /serie}.
 */
public class EventSeriesListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(EventSeriesListener.class);

    private final EventSeriesService service = new EventSeriesService();

    @Override
    public void onButtonInteraction(@NotNull ButtonInteractionEvent event) {
        String id = event.getComponentId();
        boolean create = id.startsWith(EventSeriesMessages.CREATE_PREFIX);
        if (!create && !id.startsWith(EventSeriesMessages.CANCEL_PREFIX)) {
            return;
        }
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) {
            event.reply("Cette action ne peut être utilisée que sur un serveur.").setEphemeral(true).queue();
            return;
        }

        String draftId = id.substring(create
                ? EventSeriesMessages.CREATE_PREFIX.length()
                : EventSeriesMessages.CANCEL_PREFIX.length());
        Optional<EventSeriesDraft> draft = EventSeriesDrafts.getInstance()
                .take(draftId, guild.getId(), member.getId());

        event.deferEdit().queue(hook -> {
            if (draft.isEmpty()) {
                // Un second clic pendant la création ne doit pas remplacer son compte rendu.
                hook.sendMessage("Cet aperçu a expiré ou a déjà été utilisé. Relancez `/serie` si besoin.")
                        .setEphemeral(true)
                        .queue();
            } else if (!create) {
                finish(hook, "Série annulée : rien n'a été créé.");
            } else if (!member.hasPermission(Permission.CREATE_SCHEDULED_EVENTS)) {
                finish(hook, "Vous n'avez plus la permission de créer des événements.");
            } else {
                create(hook, guild, member, draft.get());
            }
        });
    }

    private void create(InteractionHook hook, Guild guild, Member member, EventSeriesDraft draft) {
        try {
            Optional<EventSeriesSettings> settings = ModuleConfigurationService.getInstance()
                    .activeConfiguration(guild, ModuleType.EVENT_SERIES)
                    .map(EventSeriesSettings::from);
            if (settings.isEmpty()) {
                finish(hook, "Le module n'est plus actif sur ce serveur : rien n'a été créé.");
                return;
            }

            hook.editOriginal("Création en cours…").setComponents().queue();
            logger.info(
                    "Série de {} événement(s) demandée par {} sur le serveur {}",
                    draft.sessions().size(),
                    member.getId(),
                    guild.getId());
            service.create(guild, draft, settings.get()).whenComplete((report, error) -> {
                if (error != null) {
                    logger.error("Création d'une série impossible sur le serveur {}", guild.getId(), error);
                }
                finish(hook, error == null
                        ? report
                        : "La création a échoué avant le premier événement : rien n'a été créé.");
            });
        } catch (RuntimeException exception) {
            logger.error("Création d'une série impossible sur le serveur {}", guild.getId(), exception);
            finish(hook, "La configuration est temporairement indisponible : rien n'a été créé.");
        }
    }

    private static void finish(InteractionHook hook, String message) {
        hook.editOriginal(message).setEmbeds(List.of()).setComponents().queue();
    }
}
