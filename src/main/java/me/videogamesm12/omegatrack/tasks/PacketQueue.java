package me.videogamesm12.omegatrack.tasks;

import me.videogamesm12.omegatrack.OmegaTrack;
import org.geysermc.mcprotocollib.network.packet.Packet;

import java.util.Queue;

public class PacketQueue extends AbstractTask
{
    private final Queue<Packet> queue;

    public PacketQueue(final OmegaTrack omegaTrack, final Queue<Packet> queue)
    {
        super(omegaTrack);
        this.queue = queue;
    }

    @Override
    public void run()
    {
        for (int i = 0; i < this.queue.size(); i++)
        {
            if (!this.getOmegaTrack().epsilonBot.getStateManager().isOnFreedomServer())
                break;

            this.getOmegaTrack().epsilonBot.sendPacket(this.queue.poll());
        }
    }

    public void queue(final Packet packet)
    {
        queue.add(packet);
    }

    public void clear()
    {
        queue.clear();
    }
}
