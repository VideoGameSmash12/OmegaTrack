package me.videogamesm12.omegatrack.wiretap;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface IWiretap
{
    void start();

    void stop();

    void reset();

    void purge();

    boolean isLinked(UUID uuid);

    boolean isLinked(int id);

    UUID getLinkedUuid(int id);

    @Nullable
    Integer getLinkedId(UUID id);

    void link(final int id, @NotNull final UUID uuid);

    void unlink(@NotNull final UUID uuid);

    void unlink(final int id);

    List<Integer> ids();

    EpsilonBot getBot();
}
