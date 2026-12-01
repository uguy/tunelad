package org.tunelad.track.event;

/** An Album was deleted; its Tracks with audio stay with no Album, its Catalogue Tracks went with it. */
public record AlbumDeleted(String albumId) {}
