const MODES = 'major|minor|dorian|mixolydian|lydian|phrygian|locrian|ionian|aeolian';
const TUNE_KEY = new RegExp(`^([A-G][#b♯♭]?)\\s*(${MODES})$`, 'i');

/**
 * A Tune's key as people read it: "Edorian" is "E dorian", "Gmajor" is "G major". Keys that do not follow the
 * tonic-and-mode shape (a Performance's "Em") are returned as they are.
 */
export function formatKey(key: string): string {
	const match = TUNE_KEY.exec(key.trim());
	if (!match) return key;
	const [, tonic, mode] = match;
	return `${tonic[0].toUpperCase()}${tonic.slice(1)} ${mode.toLowerCase()}`;
}
