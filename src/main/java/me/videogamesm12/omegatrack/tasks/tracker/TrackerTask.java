package me.videogamesm12.omegatrack.tasks.tracker;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import me.videogamesm12.omegatrack.OmegaTrack;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundEntityTagQuery;

import java.util.List;
import java.util.TimerTask;
import java.util.UUID;

public class TrackerTask extends TimerTask
{
    private final OmegaTrack omegaTrack;

    public TrackerTask(final OmegaTrack omegaTrack)
    {
        this.omegaTrack = omegaTrack;
    }

    @Override
    public void run()
    {
        try
        {
            final List<Integer> ids = this.omegaTrack.wiretap.getUuids().values().stream().toList();

            for (int i : ids)
            {
                if (this.omegaTrack.flags.getFlags(this.omegaTrack.wiretap.getById(i)).isOptedOut())
                {
                    this.omegaTrack.wiretap.unlink(this.omegaTrack.wiretap.getById(i));
                    continue;
                }

                this.omegaTrack.epsilonBot.sendPacket(new ServerboundEntityTagQuery(i, i));
            }
        }
        catch (Exception ex)
        {
            EpsilonBot.getLogger().error("TrackerTask failed", ex);
        }
    }
}
