/**
 * Tunes: the traditional Irish pieces that never change between recordings, with their Dance type and Reference
 * transcription. Created by hand or imported from thesession.org by id; gaps in a
 * Tune's author and Reference transcription are filled by the system ({@code tune::command}).
 */
@org.springframework.modulith.ApplicationModule(
		allowedDependencies = { "infrastructure", "account" }
)
@org.springframework.lang.NonNullApi
package org.tunelad.tune;
