package me.contaria.seedqueue.interfaces;

import java.io.File;

public interface SQFileIoThread {
    /**
     * Waits until every chunk of the world in the given folder (all of its dimensions) has been written.
     */
    void seedQueue$waitUntilComplete(File worldDir) throws InterruptedException;

    /**
     * While at least one caller is waiting, the IO thread writes chunks without pausing between them.
     * Every call must be followed by {@link #seedQueue$stopWaiting}.
     */
    void seedQueue$startWaiting();

    void seedQueue$stopWaiting();
}
