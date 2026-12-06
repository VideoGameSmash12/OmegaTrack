package me.videogamesm12.omegatrack.wiretap;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.storage.OTFlags;
import me.videogamesm12.omegatrack.tasks.PacketQueue;
import org.cloudburstmc.nbt.NbtMap;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntryAction;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoRemovePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundTagQueryPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundEntityTagQuery;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public class DeltaWiretap extends SessionAdapter implements IWiretap
{
    private final Map<UUID, Integer> uuidToId = new HashMap<>();
    private final Map<Integer, UUID> idToUuid = new HashMap<>();
    private final OmegaTrack omegaTrack;
    private PacketQueue queue;

    public DeltaWiretap(final OmegaTrack omegaTrack)
    {
        this.omegaTrack = omegaTrack;
    }

    // -- IWiretap -- //

    @Override
    public void start()
    {
        // Set up our queue
        this.queue = new PacketQueue(omegaTrack, new ConcurrentLinkedQueue<>());
        this.omegaTrack.getTimer().scheduleAtFixedRate(this.queue, 0, 100);

        // Start listening for incoming packets
        this.omegaTrack.epsilonBot.getSession().addListener(this);
    }

    @Override
    public void stop()
    {
        this.queue.cancel();
        this.queue.clear();
        this.queue = null;

        // Stop listening for any packets
        this.omegaTrack.epsilonBot.getSession().removeListener(this);

        // Purge our links
        purge();
    }

    @Override
    public void reset()
    {
        // Nothing to reset, lol
    }

    @Override
    public void purge()
    {
        uuidToId.clear();
        idToUuid.clear();
    }

    @Override
    public boolean isLinked(UUID uuid)
    {
        return uuidToId.containsKey(uuid);
    }

    @Override
    public boolean isLinked(int id)
    {
        return idToUuid.containsKey(id);
    }

    @Override
    public UUID getLinkedUuid(int id)
    {
        return idToUuid.get(id);
    }

    @Override
    public Integer getLinkedId(UUID id)
    {
        return uuidToId.get(id);
    }

    @Override
    public void link(int id, @NotNull UUID uuid)
    {
        if (this.omegaTrack.flags.getFlags(uuid).isOptedOut())
            return;

        uuidToId.put(uuid, id);
        idToUuid.put(id, uuid);
    }

    @Override
    public void unlink(@NotNull UUID uuid)
    {
        final Integer id = getLinkedId(uuid);
        uuidToId.remove(uuid);
        if (id != null)
        {
            idToUuid.remove(id);
        }
    }

    @Override
    public void unlink(int id)
    {
        final UUID uuid = getLinkedUuid(id);
        idToUuid.remove(id);
        if (uuid != null)
        {
            uuidToId.remove(uuid);
        }
    }

    @Override
    public List<Integer> ids()
    {
        return new ArrayList<>(idToUuid.keySet().stream().toList());
    }

    @Override
    public EpsilonBot getBot()
    {
        return omegaTrack.epsilonBot;
    }

    // -- SessionAdapter -- //

    @Override
    public void packetReceived(Session session, Packet packet)
    {
        // Process the special response containing entity IDs of every online player.
        if (packet instanceof ClientboundTagQueryPacket tagQuery
                && tagQuery.getNbt() != null
                && tagQuery.getNbt().containsKey("DeltaEntityIDs"))
        {
            final NbtMap response = tagQuery.getNbt();
            final NbtMap uuidSet = response.getCompound("DeltaEntityIDs");
            uuidSet.forEach((uuid, tag) ->
            {
                if (tag instanceof Integer id && !isLinked(UUID.fromString(uuid)))
                {
                    // Link the entity ID with the UUID
                    link(id, UUID.fromString(uuid));
                }
                else
                {
                    System.out.println(tag);
                }
            });
        }
        // Perform certain actions when a player leaves the server
        else if (packet instanceof ClientboundPlayerInfoRemovePacket remove)
        {
            // For every player that left...
            remove.getProfileIds().forEach(entry ->
            {
                if (!isLinked(entry))
                    return;

                // Unlinks the player - Note that this may cause issues with admins that vanish, which is why we grabbed
                //                      the entity ID beforehand so that we can simply re-register them in case they are
                //                      on the server still
                unlink(entry);

                // Circumvents vanished admins being present still
                queue.queue(new ServerboundEntityTagQuery(20101111, 20140324));
            });
        }
        // Perform certain actions when a player joins the server
        else if (packet instanceof ClientboundPlayerInfoUpdatePacket playerInfo)
        {
            // Begin tracking the players and notify them of such if they opted in
            if (playerInfo.getActions().contains(PlayerListEntryAction.ADD_PLAYER))
            {
                Arrays.stream(playerInfo.getEntries()).forEach(entry ->
                {
                    final UUID uuid = entry.getProfile().getId();
                    final OTFlags.UserFlags flags = this.omegaTrack.flags.getFlags(uuid);

                    // If they aren't opted-out...
                    if (!flags.isOptedOut())
                    {
                        queue.queue(new ServerboundEntityTagQuery(20101111, 20140324));
                    }
                });
            }
        }
    }

    // -- Java -- //

    @Override
    public String toString()
    {
        return "No need to bruteforce when we already know.";
    }
}
