package org.camelia.studio.kiss.shot.acerola.services.privacy;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.modals.Modal;
import org.camelia.studio.kiss.shot.acerola.models.ServerLocale;
import org.camelia.studio.kiss.shot.acerola.utils.Messages;

/**
 * Double confirmation de {@code /config delete-data} : un bouton, puis un mot à recopier.
 */
public final class DataDeletionMessages {
    public static final String PREFIX = "data-deletion:";
    public static final String CONTINUE = PREFIX + "continue";
    public static final String CANCEL = PREFIX + "cancel";
    public static final String MODAL = PREFIX + "modal";
    public static final String WORD_FIELD = "word";

    private DataDeletionMessages() {
    }

    public static ActionRow buttons(ServerLocale locale) {
        return ActionRow.of(
                Button.danger(CONTINUE, Messages.get(locale, "delete-data.continue")),
                Button.secondary(CANCEL, Messages.get(locale, "button.reset.cancel")));
    }

    public static Modal modal(ServerLocale locale) {
        String word = Messages.get(locale, "delete-data.word");
        return Modal.create(MODAL, Messages.get(locale, "delete-data.modal.title"))
                .addComponents(Label.of(
                        Messages.get(locale, "delete-data.modal.label", word),
                        TextInput.create(WORD_FIELD, TextInputStyle.SHORT).setRequired(true).build()))
                .build();
    }

    /** Le mot des deux langues est accepté : la langue du serveur a pu changer entre les deux étapes. */
    public static boolean confirmed(String answer) {
        if (answer == null) {
            return false;
        }
        for (ServerLocale locale : ServerLocale.values()) {
            if (Messages.get(locale, "delete-data.word").equalsIgnoreCase(answer.strip())) {
                return true;
            }
        }
        return false;
    }
}
