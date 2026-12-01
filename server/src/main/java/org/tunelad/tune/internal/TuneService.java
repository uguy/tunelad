package org.tunelad.tune.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.TunePage;
import org.tunelad.tune.command.FillTune;
import org.tunelad.tune.event.TuneChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;

/** Creates, imports and lists Tunes. */
@Slf4j
@Service
public class TuneService implements TuneCatalog {

	/** A Tune and whether this call created it. */
	public record Imported(TuneDTO tune, boolean created) {}

	private final Tunes tunes;
	private final TuneSource source;
	private final TransactionalEvents events;

	TuneService(Tunes tunes, TuneSource source, TransactionalEvents events) {
		this.tunes = tunes;
		this.source = source;
		this.events = events;
	}

	/** Creates a Tune by hand; the name is required and blanks are dropped from the aliases. */
	@ReactiveTransactional
	public Mono<TuneDTO> create(AccountRef account, TuneDTO input) {
		if (input.name() == null || input.name().isBlank() || input.danceType() == null) {
			return Mono.error(new BadRequestException("A tune needs a name and a dance type."));
		}
		var aliases = input.aliases() == null ? List.<String>of()
				: input.aliases().stream().filter(a -> a != null && !a.isBlank()).map(String::trim).distinct().toList();
		var tune = new TuneDTO(null, input.name().trim(), aliases, blankToNull(input.author()), input.danceType(),
				blankToNull(input.key()), null, blankToNull(input.abc()));
		return tunes.insert(tune, account.id()).flatMap(inserted -> announced(inserted, Origin.ACCOUNT));
	}

	/**
	 * The Tune of this thesession.org id: the existing one, or a new one read from thesession.org. Fails with
	 * {@link NotFoundException} when thesession.org does not know the id.
	 */
	@ReactiveTransactional
	public Mono<Imported> importTune(AccountRef account, int sourceId) {
		return importTune(account, sourceId, Origin.ACCOUNT);
	}

	/** Like {@link #importTune(AccountRef, int)}, announcing a Tune this call created with the origin. */
	@ReactiveTransactional
	Mono<Imported> importTune(AccountRef account, int sourceId, Origin origin) {
		return tunes.findBySourceId(sourceId).map(tune -> new Imported(tune, false))
				.switchIfEmpty(Mono.defer(() -> source.fetch(sourceId)
						.switchIfEmpty(Mono.error(() -> new NotFoundException("thesession.org has no tune " + sourceId)))
						.flatMap(found -> tunes.insert(new TuneDTO(null, found.name(), found.aliases(), found.author(),
								found.danceType(), found.key(), found.sourceId(), found.abc()), account.id()))
						.flatMap(tune -> announced(tune, origin).map(announcedTune -> new Imported(announcedTune, true)))
						// two imports of one id at once: the loser's insert did nothing, so read the winner's
						.switchIfEmpty(Mono.defer(() -> tunes.findBySourceId(sourceId).map(tune -> new Imported(tune, false))))));
	}

	/** A Tune read whole from thesession.org by its id has nothing to enrich: it is announced as an import. */
	@Override
	@ReactiveTransactional
	public Mono<TuneDTO> findOrImport(AccountRef owner, int sourceId) {
		return importTune(owner, sourceId, Origin.IMPORT).map(Imported::tune)
				.onErrorResume(error -> {
					log.warn("Could not find or import thesession.org tune {}: {}", sourceId, error.toString());
					return Mono.empty();
				});
	}

	@Override
	@ReactiveTransactional
	public Mono<TuneDTO> execute(FillTune command) {
		var author = blankToNull(command.author());
		var abc = blankToNull(command.abc());
		var key = blankToNull(command.key());
		if (author == null && abc == null && key == null) {
			return tunes.findById(command.tuneId());
		}
		return tunes.fillGaps(command.tuneId(), author, abc, key).flatMap(filled -> announced(filled, Origin.ENRICHMENT))
				.switchIfEmpty(Mono.defer(() -> tunes.findById(command.tuneId())));
	}

	/** Announces the Tune once the transaction commits. */
	private Mono<TuneDTO> announced(TuneDTO tune, Origin origin) {
		return events.publish(new TuneChanged(tune.id(), origin)).thenReturn(tune);
	}

	/** A page of at most {@code limit} Tunes after the cursor {@code after} (the first page when null). */
	public Mono<TunePage> list(DanceType type, String text, String after, int limit) {
		return Mono.fromSupplier(() -> after == null || after.isBlank() ? null : TuneCursor.decode(after))
				.map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
				.flatMap(cursor -> tunes.search(type, text, cursor.orElse(null), limit + 1).collectList()).map(found -> {
			var page = found.subList(0, Math.min(limit, found.size()));
			var next = found.size() > limit ? page.get(page.size() - 1).cursor().encode() : null;
			return new TunePage(page.stream().map(Tunes.Positioned::tune).toList(), next);
		});
	}

	@Override
	public Flux<TuneDTO> findAllById(Collection<String> ids) {
		return tunes.findAllById(ids);
	}

	@Override
	public Mono<TuneDTO> findByNameAndType(String name, DanceType type) {
		if (name == null || name.isBlank() || type == null) {
			return Mono.empty();
		}
		return tunes.findAllByNameAndType(name.strip(), type).collectList().filter(found -> found.size() == 1).map(found -> found.get(0));
	}

	@Override
	public Mono<java.util.Map<Integer, TuneDTO>> findBySourceIds(Collection<Integer> sourceIds) {
		return tunes.findAllBySourceId(sourceIds).collectMap(TuneDTO::sourceId);
	}

	public Mono<TuneDTO> findById(String id) {
		return tunes.findById(id).switchIfEmpty(Mono.error(() -> new NotFoundException("No tune found for id: " + id)));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
