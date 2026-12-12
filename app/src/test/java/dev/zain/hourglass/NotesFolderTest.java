package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NotesFolderTest {
    @Test
    public void blankMeansNoFolder() {
        assertEquals("", Notes.folder(""));
        assertEquals("", Notes.folder("  "));
        assertEquals("", Notes.folder("/"));
        assertEquals("", Notes.folder(null));
    }

    @Test
    public void folderAlwaysEndsInSlash() {
        // without the slash "notes" would also match "notes-applications/cv.md"
        assertEquals("notes/", Notes.folder("notes"));
        assertEquals("notes/", Notes.folder("/notes/"));
        assertEquals("notes/uni/", Notes.folder("./notes/uni"));
    }
}
