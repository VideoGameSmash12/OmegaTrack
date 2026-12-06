package me.videogamesm12.omegatrack.wiretap;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import lombok.Getter;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.storage.OTConfig;
import me.videogamesm12.omegatrack.storage.OTFlags;
import me.videogamesm12.omegatrack.tasks.PacketQueue;
import me.videogamesm12.omegatrack.tasks.wiretap.SimpleBruteforceTask;
import me.videogamesm12.omegatrack.util.UUIDUtil;
import org.cloudburstmc.math.vector.Vector3i;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntryAction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.object.Direction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerAction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoRemovePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerInfoUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundTagQueryPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundSetCreativeModeSlotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundEntityTagQuery;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerActionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSetCarriedItemPacket;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public class BruteforceWiretap extends SessionAdapter implements IWiretap
{
    private static final long DROP_INTERVAL_THRESHOLD = 30_000;
    //--
    private final Map<UUID, Integer> uuidToId = new HashMap<>();
    private final Map<Integer, UUID> idToUuid = new HashMap<>();
    private final OmegaTrack omegaTrack;
    //--
    private PacketQueue dropQueue;
    @Getter
    private PacketQueue bruteforceQueue;
    //--
    private SimpleBruteforceTask incrementalBruteforcer;
    private SimpleBruteforceTask decrementalBruteforcer;
    //--
    // The timestamp representing the last time we ran /spawnmob squid 1
    private long lastItemDropAttempt;
    @Getter
    // The highest known numeric entity ID
    private int highestKnownEntityId;

    public BruteforceWiretap(final OmegaTrack omegaTrack)
    {
        this.omegaTrack = omegaTrack;
    }

    // -- IWiretap -- //

    @Override
    public void start()
    {
        // Queue for sending messages like "drop item"
        this.dropQueue = new PacketQueue(omegaTrack, new ConcurrentLinkedQueue<>());
        this.omegaTrack.getTimer().scheduleAtFixedRate(this.dropQueue, 0, 50);

        // Queue for bruteforcing entity IDs
        this.bruteforceQueue = new PacketQueue(omegaTrack, new ConcurrentLinkedQueue<>());
        this.omegaTrack.getTimer().scheduleAtFixedRate(this.bruteforceQueue, 0, 50);

        // Start listening for incoming packets
        this.omegaTrack.epsilonBot.getSession().addListener(this);
    }

    @Override
    public void stop()
    {
        // Kill our drop queue
        this.dropQueue.cancel();
        this.dropQueue.clear();
        this.dropQueue = null;

        // Kill our bruteforcers
        if (incrementalBruteforcer != null)
        {
            incrementalBruteforcer.cancel();
            incrementalBruteforcer = null;
        }
        if (decrementalBruteforcer != null)
        {
            decrementalBruteforcer.cancel();
            decrementalBruteforcer = null;
        }

        // Kill our bruteforcer queue
        this.bruteforceQueue.cancel();
        this.bruteforceQueue.clear();
        this.bruteforceQueue = null;

        // Stop listening for any packets
        this.omegaTrack.epsilonBot.getSession().removeListener(this);

        // Purge our links
        purge();
    }

    @Override
    public void reset()
    {
        if (incrementalBruteforcer != null) incrementalBruteforcer.reset(0);
        if (decrementalBruteforcer != null) decrementalBruteforcer.reset(highestKnownEntityId);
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

    // -- Session Adapter -- //

    @Override
    public void packetReceived(Session session, Packet packet)
    {
        // We listen for a few types of packets as we collect entity -> UUIDs in a few different ways:
        //  - If we physically see a player entity, we automatically link their numeric ID with their entity UUID. Since
        //    most players start at spawn, the bot always tries to reach the spawn every or so 5 minutes.
        //
        //  - If we receive a response from the server

        switch (packet)
        {
            case ClientboundLoginPacket login ->
            {
                // We logged in, now what's our ID?
                int myId = login.getEntityId();

                // Is it the newest ID we know?
                if (myId > highestKnownEntityId)
                {
                    highestKnownEntityId = myId;
                }

                // Cool, storing that in the list.
                link(myId, this.omegaTrack.epsilonBot.getUuid());

                // Set up the bruteforcers (if applicable)
                if (incrementalBruteforcer != null)
                {
                    highestKnownEntityId = myId;
                    resetIncrementalBruteforcer(0);
                    resetBackwardsBruteforcer(myId);
                }
                else
                {
                    setup();
                }
            }
            //
            case ClientboundTagQueryPacket tagQuery
                    when tagQuery.getNbt() != null && tagQuery.getNbt().containsKey("EnderItems") ->
            {
                // We just link UUIDs with entity IDs here.
                int id = tagQuery.getTransactionId();

                // ID is already linked, so let's not even bother
                if (isLinked(id))
                    return;

                final Object uuidObject = tagQuery.getNbt().get("UUID");
                UUID uuid;
                if (uuidObject instanceof String string)
                {
                    uuid = UUID.fromString(string);
                } else
                {
                    uuid = UUIDUtil.fromIntArray((int[]) uuidObject);
                }

                // Refuse to link entities that are already linked somewhere else or have opted out of being tracked
                if (!isLinked(uuid))
                {
                    link(id, uuid);
                }
            }
            // If an entity spawns in and its ID is higher than our known maximum ID, reset the backwards bruteforcer. We
            //  use this to find out what the latest entity ID is when a player joins so that we can index them faster.
            case ClientboundAddEntityPacket addEntity
                    when omegaTrack.epsilonBot.getStateManager().isOnFreedomServer() ->
            {
                int entityId = addEntity.getEntityId();

                if (addEntity.getType() == EntityType.PLAYER)
                {
                    // Link ourselves because we know our current entity ID
                    if (addEntity.getUuid().equals(this.omegaTrack.epsilonBot.getUuid()))
                    {
                        link(entityId, this.omegaTrack.epsilonBot.getUuid());
                        resetBackwardsBruteforcer(entityId);
                    }
                    // Manually link the entity ID with the UUID, bypassing brute-forcing attempts entirely
                    else
                    {
                        UUID uuid = addEntity.getUuid();
                        link(entityId, uuid);
                    }
                }

                // Reset the backwards bruteforcer if the max ID is less than the ID of the player that teleported to you
                if (addEntity.getType() == EntityType.ITEM
                        && entityId > highestKnownEntityId)
                {
                    highestKnownEntityId = entityId;
                    resetBackwardsBruteforcer(entityId);
                }
            }
            case ClientboundPlayerInfoUpdatePacket playerInfo
                    when omegaTrack.epsilonBot.getStateManager().isOnFreedomServer() ->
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
                            // Attempt to find the latest entity ID by spawning in a Squid
                            dropItemToFindLatestEntityId();
                        }
                    });
                }
            }
            case ClientboundPlayerInfoRemovePacket remove ->
            {
                // For every player that left...
                remove.getProfileIds().forEach(entry ->
                {
                    if (!isLinked(entry))
                        return;

                    final Integer numeric = getLinkedId(entry);

                    if (numeric != null)
                    {

                        // Unlinks the player - Note that this may cause issues with admins that vanish, which is why we
                        //                      grabbed the entity ID beforehand so that we can simply re-register them
                        //                      in case they are on the server still
                        unlink(entry);

                        // Circumvents vanished admins being present still by simply checking if the player is actually
                        //  still on the server.
                        bruteforceQueue.queue(new ServerboundEntityTagQuery(numeric, numeric));
                    }
                });
            }
            default ->
            {
            }
        }
    }

    // -- Java -- //

    @Override
    public String toString()
    {
        return "Incremental: " + incrementalBruteforcer.get() + ", Decremental: " + decrementalBruteforcer.get();
    }

    // -- Methods -- //

    private void setup()
    {
        if (incrementalBruteforcer != null)
        {
            incrementalBruteforcer.cancel();
        }

        incrementalBruteforcer = new SimpleBruteforceTask(omegaTrack, this, 0, 1);
        omegaTrack.getTimer().schedule(incrementalBruteforcer, 0, 25);

        if (decrementalBruteforcer != null)
        {
            decrementalBruteforcer.cancel();
        }

        decrementalBruteforcer = new SimpleBruteforceTask(omegaTrack, this, highestKnownEntityId, -1);
        omegaTrack.getTimer().schedule(decrementalBruteforcer, 0, 10);
    }

    public void resetIncrementalBruteforcer(int id)
    {
        incrementalBruteforcer.reset(id);
    }

    public void resetBackwardsBruteforcer(int id)
    {
        decrementalBruteforcer.reset(id);
    }

    private void dropItemToFindLatestEntityId()
    {
        // Avoid spamming items in high traffic areas
        if (System.currentTimeMillis() - lastItemDropAttempt < DROP_INTERVAL_THRESHOLD)
        {
            return;
        }

        lastItemDropAttempt = System.currentTimeMillis();

        // Set our current item slot ID to 0
        dropQueue.queue(new ServerboundSetCarriedItemPacket(0));
        // Set the item in this slot to something we know
        dropQueue.queue(new ServerboundSetCreativeModeSlotPacket((short) 36, new ItemStack(2)));
        // Drop the item
        dropQueue.queue(new ServerboundPlayerActionPacket(PlayerAction.DROP_ITEM, Vector3i.FORWARD, Direction.NORTH, 1337));
    }
}
