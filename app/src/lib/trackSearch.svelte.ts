/**
 * The search of the Tracks, typed in the header on any page and run by the Tracks page: what is typed is not what is
 * searched until it is submitted.
 */
class TrackSearch {
	/** The text in the search field. */
	text = $state('');
	/** The text last submitted. */
	submitted = $state('');
	/** Counts the submissions, so that searching the same text again reloads the list. */
	submissions = $state(0);

	submit() {
		this.submitted = this.text;
		this.submissions++;
	}

	clear() {
		this.text = '';
		this.submit();
	}
}

export const trackSearch = new TrackSearch();
