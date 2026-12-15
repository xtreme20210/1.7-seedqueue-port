package me.contaria.seedqueue.interfaces;

/**
 * 1.7.10 only: plains set their decorator's flower and grass counts per chunk, see PlainsBiomeMixin.
 */
public interface SQBiomeDecorator {
    void seedQueue$setThreadedFlowersPerChunk(int flowersPerChunk);

    void seedQueue$setThreadedGrassPerChunk(int grassPerChunk);
}
