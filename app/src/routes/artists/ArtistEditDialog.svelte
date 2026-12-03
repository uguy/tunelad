<script lang="ts">
	import { onDestroy, tick, untrack } from 'svelte';
	import ArtistService, {
		ArtistError,
		type Artist,
		type ArtistField,
		type ArtistKind,
		type Membership
	} from '#lib/artists.js';
	import { foundMessage } from '#lib/enrichment.js';
	import BioCredit from '#lib/ui/BioCredit.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import FoundBy from '#lib/ui/FoundBy.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import ArtistAvatar from './ArtistAvatar.svelte';
	import ArtistMembershipEditor, { type MembershipRow } from './ArtistMembershipEditor.svelte';

	interface Props {
		/** The Artist whole, as `GET /api/artists/{id}` gives it. */
		artist: Artist;
		/** Something was saved: the page reads the Artist again. `photoChanged` tells to bypass the browser's cached image. */
		onsaved: (photoChanged: boolean) => void;
		/** The dialog has closed, whatever closed it. */
		onclose: () => void;
	}

	let { artist, onsaved, onclose }: Props = $props();

	const service = new ArtistService();
	const uid = $props.id();
	/** The Artist as it is saved: "Search the net" moves it on, for what the Account has not changed. */
	let initial = $state.raw(untrack(() => artist));

	let open = $state(true);
	let formElement: HTMLFormElement | undefined = $state();

	let nextKey = 0;
	const rowsOf = (people: Artist['members']): MembershipRow[] =>
		people.map((p) => ({
			key: nextKey++,
			name: p.name,
			from: p.from ?? null,
			until: p.until ?? null
		}));

	let name = $state(untrack(() => initial.name));
	let kind = $state<'' | ArtistKind>(untrack(() => initial.kind ?? ''));
	let origin = $state(untrack(() => initial.origin ?? ''));
	let activeSince = $state<number | null>(untrack(() => initial.activeSince ?? null));
	let instruments = $state<string[]>(untrack(() => [...(initial.instruments ?? [])]));
	let instrumentDraft = $state('');
	let bio = $state(untrack(() => initial.bio ?? ''));
	let website = $state(untrack(() => initial.website ?? ''));
	let members = $state<MembershipRow[]>(untrack(() => rowsOf(initial.members)));
	let bands = $state<MembershipRow[]>(untrack(() => rowsOf(initial.bands)));

	/** The photo chosen with "Change photo", sent on Save; `removePhoto` asks for the initials instead. */
	let newPhoto = $state.raw<File | null>(null);
	let removePhoto = $state(false);
	let previewUrl = $state<string | null>(null);
	let fileInput: HTMLInputElement | undefined = $state();

	let saving = $state(false);
	let errors = $state<Partial<Record<ArtistField | 'general', string>>>({});
	let announcement = $state('');
	let announced = $state(0);
	/** What a failed Save already applied, which a second try does not send again. */
	const applied = { name: false, kind: false, profile: false, relation: false, photo: false };

	onDestroy(() => {
		if (previewUrl) URL.revokeObjectURL(previewUrl);
	});

	function announce(text: string) {
		announcement = text;
		announced++;
	}

	const shownPhoto = $derived({
		name: initial.name,
		photoUrl: previewUrl ?? (removePhoto ? null : initial.photoUrl)
	});
	const hasPhoto = $derived(previewUrl !== null || (!removePhoto && !!initial.photoUrl));

	function choosePhoto(event: Event) {
		const file = (event.currentTarget as HTMLInputElement).files?.[0];
		if (!file) return;
		if (previewUrl) URL.revokeObjectURL(previewUrl);
		newPhoto = file;
		removePhoto = false;
		previewUrl = URL.createObjectURL(file);
		errors.photo = '';
		announce('New photo chosen, saved with Save');
	}

	function dropPhoto() {
		if (previewUrl) URL.revokeObjectURL(previewUrl);
		previewUrl = null;
		newPhoto = null;
		removePhoto = true;
		if (fileInput) fileInput.value = '';
		announce('Photo removed, saved with Save');
	}

	function addInstrument() {
		const text = instrumentDraft.trim();
		if (!text) return;
		if (instruments.some((i) => i.toLowerCase() === text.toLowerCase())) {
			announce(`${text} is already listed`);
		} else {
			instruments = [...instruments, text];
			announce(`Added ${text}`);
		}
		instrumentDraft = '';
	}

	async function dropInstrument(index: number) {
		const gone = instruments[index];
		instruments = instruments.filter((_, i) => i !== index);
		announce(`Removed ${gone}`);
		await tick();
		document.getElementById(`${uid}-instrument`)?.focus();
	}

	/** Enter in the instrument field adds the token and does not save the dialog. */
	function instrumentKey(event: KeyboardEvent) {
		if (event.key !== 'Enter') return;
		event.preventDefault();
		addInstrument();
	}

	/** The rows with a name, as they are sent: years left empty are left out. */
	const toMemberships = (rows: MembershipRow[]): Membership[] =>
		rows
			.filter((row) => row.name.trim())
			.map((row) => ({ name: row.name.trim(), from: row.from || null, until: row.until || null }));
	const initialMemberships = (people: Artist['members']): Membership[] =>
		people.map((p) => ({ name: p.name, from: p.from ?? null, until: p.until ?? null }));
	const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

	const nameChanged = $derived(name.trim() !== initial.name);
	const kindChanged = $derived(kind !== (initial.kind ?? ''));
	const profileChanged = $derived(
		origin.trim() !== (initial.origin ?? '') ||
			(activeSince || null) !== (initial.activeSince ?? null) ||
			!same(instruments, initial.instruments ?? []) ||
			bio.trim() !== (initial.bio ?? '') ||
			website.trim() !== (initial.website ?? '')
	);
	const membersChanged = $derived(
		kind === 'band' && !same(toMemberships(members), initialMemberships(initial.members))
	);
	const bandsChanged = $derived(
		kind === 'musician' && !same(toMemberships(bands), initialMemberships(initial.bands))
	);

	/** Whether the field still holds what is saved: only such a field takes what the search found, and is marked. */
	const unchanged = $derived({
		kind: !kindChanged,
		origin: origin.trim() === (initial.origin ?? ''),
		activeSince: (activeSince || null) === (initial.activeSince ?? null),
		instruments: same(instruments, initial.instruments ?? []),
		bio: bio.trim() === (initial.bio ?? ''),
		website: website.trim() === (initial.website ?? '')
	});

	/**
	 * "Search the net": the server fills the empty details, and so do the fields of the form that the Account has not
	 * changed. A field they changed keeps their value and stays a change.
	 */
	async function searchTheNet(): Promise<string> {
		const found = await service.enrich(initial.id);
		const a = found.artist;
		const now = unchanged;
		const kept = initial;
		const sameMembers = same(toMemberships(members), initialMemberships(kept.members));
		const sameBands = same(toMemberships(bands), initialMemberships(kept.bands));
		if (now.kind) kind = a.kind ?? '';
		if (now.origin) origin = a.origin ?? '';
		if (now.activeSince) activeSince = a.activeSince ?? null;
		if (now.instruments) instruments = [...(a.instruments ?? [])];
		if (now.bio) bio = a.bio ?? '';
		if (now.website) website = a.website ?? '';
		if (sameMembers) members = rowsOf(a.members);
		if (sameBands) bands = rowsOf(a.bands);
		const photoPending = newPhoto !== null || removePhoto;
		initial = {
			...a,
			name: kept.name,
			kind: now.kind ? a.kind : kept.kind,
			origin: now.origin ? a.origin : kept.origin,
			activeSince: now.activeSince ? a.activeSince : kept.activeSince,
			instruments: now.instruments ? a.instruments : kept.instruments,
			bio: now.bio ? a.bio : kept.bio,
			website: now.website ? a.website : kept.website,
			members: sameMembers ? a.members : kept.members,
			bands: sameBands ? a.bands : kept.bands,
			photoUrl: photoPending
				? kept.photoUrl
				: a.photoUrl && found.filled.includes('photo')
					? `${a.photoUrl}?v=${Date.now()}`
					: a.photoUrl
		};
		onsaved(found.filled.includes('photo'));
		return foundMessage(found);
	}

	async function save(event: SubmitEvent) {
		event.preventDefault();
		errors = {};
		if (!name.trim()) errors.name = 'The artist needs a name.';
		if (activeSince !== null && !Number.isInteger(activeSince)) {
			errors.activeSince = 'The year must be a whole number.';
		}
		if (Object.keys(errors).length > 0) return focusFirstError();

		saving = true;
		let touched = Object.values(applied).some(Boolean);
		try {
			if (nameChanged && !applied.name) {
				await service.rename(initial.id, name.trim());
				applied.name = touched = true;
			}
			if (kindChanged && !applied.kind) {
				await service.setKind(initial.id, kind === '' ? null : kind);
				applied.kind = touched = true;
			}
			if (profileChanged && !applied.profile) {
				await service.setProfile(initial.id, {
					origin,
					activeSince: activeSince || null,
					instruments,
					bio,
					website
				});
				applied.profile = touched = true;
			}
			if (!applied.relation && (membersChanged || bandsChanged)) {
				if (membersChanged) await service.setMembers(initial.id, toMemberships(members));
				else await service.setBands(initial.id, toMemberships(bands));
				applied.relation = touched = true;
			}
			if (!applied.photo && (newPhoto || removePhoto)) {
				if (newPhoto) await service.setPhoto(initial.id, newPhoto);
				else await service.removePhoto(initial.id);
				applied.photo = touched = true;
			}
			onsaved(applied.photo);
			open = false;
		} catch (e) {
			if (touched) onsaved(applied.photo);
			if (e instanceof ArtistError && e.field) errors[e.field] = e.message;
			else errors.general = e instanceof Error ? e.message : 'The artist could not be saved.';
			await focusFirstError();
		} finally {
			saving = false;
		}
	}

	async function focusFirstError() {
		await tick();
		const invalid = formElement?.querySelector<HTMLElement>('[aria-invalid="true"]');
		// a radio group takes the focus on its chosen radio
		(invalid?.getAttribute('role') === 'radiogroup'
			? invalid.querySelector<HTMLElement>('input:checked')
			: invalid
		)?.focus();
	}

	const inputClass =
		'mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
	const kinds = [
		['', 'Unclassified'],
		['musician', 'Musician'],
		['band', 'Band']
	] as const;
</script>

<Dialog bind:open wide title="Edit details" {onclose}>
	<form
		bind:this={formElement}
		class="flex flex-col gap-4"
		aria-label="Edit details of {initial.name}"
		novalidate
		onsubmit={save}
	>
		<div class="flex flex-wrap items-center gap-4">
			<ArtistAvatar artist={shownPhoto} alt="Photo of {initial.name}" class="h-24 w-24 text-3xl" />
			<div class="flex flex-wrap gap-2">
				<input
					bind:this={fileInput}
					type="file"
					class="sr-only"
					accept="image/jpeg,image/png,image/webp"
					aria-label="Photo image"
					tabindex="-1"
					onchange={choosePhoto}
				/>
				<button type="button" class="btn-quiet" onclick={() => fileInput?.click()}>
					Change photo
				</button>
				{#if hasPhoto}
					<button type="button" class="btn-quiet" onclick={dropPhoto}>Remove photo</button>
				{/if}
			</div>
			<SearchTheNet search={searchTheNet} />
			{#if errors.photo}
				<p id="{uid}-photo-error" class="basis-full text-sm text-danger" role="alert">
					{errors.photo}
				</p>
			{/if}
		</div>

		<div>
			<label class="block text-sm font-medium" for="{uid}-name">Name</label>
			<input
				id="{uid}-name"
				class={inputClass}
				required
				maxlength={200}
				bind:value={name}
				aria-invalid={errors.name ? 'true' : undefined}
				aria-describedby={errors.name ? `${uid}-name-error` : undefined}
			/>
			{#if errors.name}
				<p id="{uid}-name-error" class="mt-1 text-sm text-danger">{errors.name}</p>
			{/if}
		</div>

		<fieldset
			role="radiogroup"
			aria-invalid={errors.kind ? 'true' : undefined}
			aria-describedby={errors.kind ? `${uid}-kind-error` : undefined}
		>
			<legend class="text-sm font-medium">
				Kind
				{#if unchanged.kind}<FoundBy source={initial.kindSource} />{/if}
			</legend>
			<div class="mt-1 inline-flex flex-wrap gap-1 rounded-md border border-line p-1">
				{#each kinds as [value, label] (value)}
					<label
						class="hit cursor-pointer rounded px-3 text-sm font-medium has-checked:bg-accent-soft has-checked:text-accent-ink has-focus-visible:ring-2 has-focus-visible:ring-accent {kind ===
						value
							? ''
							: 'text-ink-muted hover:text-ink'}"
					>
						<input type="radio" class="sr-only" name="{uid}-kind" {value} bind:group={kind} />
						{label}
					</label>
				{/each}
			</div>
			{#if errors.kind}
				<p id="{uid}-kind-error" class="mt-1 text-sm text-danger">{errors.kind}</p>
			{/if}
		</fieldset>

		<div class="grid gap-3 sm:grid-cols-[minmax(0,1fr)_10rem]">
			<label class="block text-sm font-medium">
				<span>
					Origin {#if unchanged.origin}<FoundBy source={initial.detailSources?.origin} />{/if}
				</span>
				<input class={inputClass} maxlength={200} bind:value={origin} />
			</label>
			<div>
				<label class="block text-sm font-medium" for="{uid}-since">
					Active since
					{#if unchanged.activeSince}<FoundBy source={initial.detailSources?.activeSince} />{/if}
				</label>
				<input
					id="{uid}-since"
					type="number"
					inputmode="numeric"
					class={inputClass}
					placeholder="Year"
					bind:value={activeSince}
					aria-invalid={errors.activeSince ? 'true' : undefined}
					aria-describedby={errors.activeSince ? `${uid}-since-error` : undefined}
				/>
			</div>
		</div>
		{#if errors.activeSince}
			<p id="{uid}-since-error" class="-mt-2 text-sm text-danger">{errors.activeSince}</p>
		{/if}

		<div>
			<label class="block text-sm font-medium" for="{uid}-instrument">
				Instruments
				{#if unchanged.instruments}<FoundBy source={initial.detailSources?.instruments} />{/if}
			</label>
			{#if instruments.length > 0}
				<ul class="mt-1 flex flex-wrap gap-2" aria-label="Instruments of {initial.name}">
					{#each instruments as instrument, index (instrument)}
						<li class="inline-flex items-center gap-1 rounded-full bg-chip pl-3 text-sm">
							{instrument}
							<button
								type="button"
								class="hit h-9 w-9 rounded-full text-ink-muted hover:text-ink"
								aria-label="Remove {instrument}"
								onclick={() => void dropInstrument(index)}
							>
								<span aria-hidden="true">×</span>
							</button>
						</li>
					{/each}
				</ul>
			{/if}
			<div class="mt-1 flex gap-2">
				<input
					id="{uid}-instrument"
					class="block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent"
					placeholder="Add an instrument"
					maxlength={100}
					bind:value={instrumentDraft}
					onkeydown={instrumentKey}
				/>
				<button type="button" class="btn-quiet" onclick={addInstrument}>Add</button>
			</div>
		</div>

		<label class="block text-sm font-medium">
			Bio (optional)
			<textarea
				class={inputClass}
				rows="4"
				placeholder="A few lines: style, region, notable recordings…"
				bind:value={bio}></textarea>
		</label>
		{#if unchanged.bio && bio}
			<BioCredit source={initial.detailSources?.bio} url={initial.bioUrl} class="-mt-3" />
		{/if}

		<div>
			<label class="block text-sm font-medium" for="{uid}-website">
				Website
				{#if unchanged.website}<FoundBy source={initial.detailSources?.website} />{/if}
			</label>
			<input
				id="{uid}-website"
				type="url"
				class={inputClass}
				placeholder="https://"
				bind:value={website}
				aria-invalid={errors.website ? 'true' : undefined}
				aria-describedby={errors.website ? `${uid}-website-error` : undefined}
			/>
			{#if errors.website}
				<p id="{uid}-website-error" class="mt-1 text-sm text-danger">{errors.website}</p>
			{/if}
		</div>

		{#if kind === 'band'}
			<ArtistMembershipEditor
				bind:rows={members}
				legend="Members"
				noun="member"
				suggest={(typed) => service.suggest(typed)}
				error={errors.members}
				errorId="{uid}-members-error"
				{announce}
			/>
		{:else if kind === 'musician'}
			<ArtistMembershipEditor
				bind:rows={bands}
				legend="Member of bands"
				noun="band"
				suggest={(typed) => service.suggest(typed)}
				error={errors.bands}
				errorId="{uid}-bands-error"
				{announce}
			/>
		{:else}
			<p class="text-sm text-ink-muted">Choose Musician or Band to list bands or members.</p>
		{/if}

		<p class="sr-only" role="status" aria-live="polite" data-testid="artist-edit-announcer">
			{#key announced}{announcement}{/key}
		</p>

		{#if errors.general}
			<p role="alert" class="text-sm text-danger">{errors.general}</p>
		{/if}

		<div
			class="sticky bottom-0 -mx-5 -mb-4 flex flex-wrap gap-2 border-t border-line bg-surface px-5 py-3"
		>
			<button type="submit" class="btn-accent" disabled={saving}>Save</button>
			<button type="button" class="btn-quiet" onclick={() => (open = false)}>Cancel</button>
		</div>
	</form>
</Dialog>
