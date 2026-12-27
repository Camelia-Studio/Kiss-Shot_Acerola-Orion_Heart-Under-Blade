package org.camelia.studio.kiss.shot.acerola.services.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;

/**
 * Crée les séances une par une, dans l'ordre. Au premier échec, supprime celles déjà créées :
 * une série n'est jamais laissée à moitié faite sans le signaler.
 *
 * @param <S> séance à créer
 * @param <E> événement créé
 */
public final class EventSeriesCreation<S, E> {
    private final Function<S, CompletableFuture<E>> create;
    private final Function<E, CompletableFuture<Void>> delete;

    public EventSeriesCreation(
            Function<S, CompletableFuture<E>> create,
            Function<E, CompletableFuture<Void>> delete
    ) {
        this.create = create;
        this.delete = delete;
    }

    public CompletableFuture<Result<E>> run(List<S> sessions) {
        return createFrom(sessions, 0, new ArrayList<>());
    }

    private CompletableFuture<Result<E>> createFrom(List<S> sessions, int index, List<E> created) {
        if (index == sessions.size()) {
            return CompletableFuture.completedFuture(new Result<>(created, Optional.empty()));
        }
        return attempt(create, sessions.get(index))
                .handle((event, failure) -> {
                    if (failure != null) {
                        return rollBack(created, cause(failure));
                    }
                    created.add(event);
                    return createFrom(sessions, index + 1, created);
                })
                .thenCompose(Function.identity());
    }

    private CompletableFuture<Result<E>> rollBack(List<E> created, Throwable failure) {
        List<CompletableFuture<Optional<E>>> deletions = created.stream()
                .map(event -> attempt(delete, event)
                        .handle((ignored, error) -> error == null ? Optional.<E>empty() : Optional.of(event)))
                .toList();
        return CompletableFuture.allOf(deletions.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> new Result<>(
                        deletions.stream().flatMap(deletion -> deletion.join().stream()).toList(),
                        Optional.of(failure)));
    }

    // JDA lève directement une exception quand une permission manque, avant tout appel à Discord.
    private static <I, O> CompletableFuture<O> attempt(Function<I, CompletableFuture<O>> action, I input) {
        try {
            return action.apply(input);
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }

    private static Throwable cause(Throwable failure) {
        return failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
    }

    /**
     * @param events  événements présents sur le serveur : toute la série en cas de succès,
     *                sinon ceux qui n'ont pas pu être supprimés
     * @param failure ce qui a interrompu la création
     */
    public record Result<E>(List<E> events, Optional<Throwable> failure) {
        public Result {
            events = List.copyOf(events);
        }
    }
}
