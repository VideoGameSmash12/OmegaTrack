package me.videogamesm12.omegatrack.tasks;

import lombok.Getter;
import me.videogamesm12.omegatrack.OmegaTrack;
import org.jetbrains.annotations.NotNull;

import java.util.TimerTask;

public abstract class AbstractTask extends TimerTask
{
    @Getter
    private final OmegaTrack omegaTrack;

    public AbstractTask(@NotNull final OmegaTrack omegaTrack)
    {
        this.omegaTrack = omegaTrack;
    }
}
