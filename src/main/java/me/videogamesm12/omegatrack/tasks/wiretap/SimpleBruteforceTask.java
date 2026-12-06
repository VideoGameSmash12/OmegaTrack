package me.videogamesm12.omegatrack.tasks.wiretap;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import lombok.Setter;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.tasks.AbstractTask;
import me.videogamesm12.omegatrack.wiretap.BruteforceWiretap;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundEntityTagQuery;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicInteger;

public class SimpleBruteforceTask extends AbstractTask
{
    private final BruteforceWiretap bruteforcer;
    private final int direction;
    @Setter
    private AtomicInteger value;

    public SimpleBruteforceTask(@NotNull final OmegaTrack omegaTrack,
                                @NotNull final BruteforceWiretap bruteforcer,
                                int value,
                                int direction)
    {
        super(omegaTrack);

        if (direction == 0)
        {
            throw new IllegalArgumentException("Bruteforce tasks with a direction of 0 would never get anywhere");
        }

        this.bruteforcer = bruteforcer;
        this.value = new AtomicInteger(value);
        this.direction = direction;
    }

    @Override
    public void run()
    {
        // Reset automatically if we are not on the freedom server
        if (!getOmegaTrack().epsilonBot.getStateManager().isOnFreedomServer())
        {
            value.set(-1);
            return;
        }

        // If we have a negative entity ID (normally should be impossible on a server like TFreedom), cancel the task
        if (value.get() == 0 && direction < 0)
        {
            return;
        }

        int id = value.addAndGet(direction);

        // Already linked? Don't query for them
        if (bruteforcer.isLinked(value.get()))
        {
            return;
        }

        bruteforcer.getBruteforceQueue().queue(new ServerboundEntityTagQuery(id, id));
    }

    public int get()
    {
        return value.get();
    }

    public void reset(int value)
    {
        this.value.set(value);
    }
}
