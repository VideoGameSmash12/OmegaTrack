package me.videogamesm12.omegatrack;

import com.github.hhhzzzsss.epsilonbot.EpsilonBot;
import com.github.hhhzzzsss.epsilonbot.listeners.ConnectListener;
import com.github.hhhzzzsss.epsilonbot.listeners.DisconnectListener;
import lombok.Getter;
import me.videogamesm12.omegatrack.exception.StartFailureException;
import me.videogamesm12.omegatrack.storage.OTConfig;
import me.videogamesm12.omegatrack.storage.OTFlags;
import me.videogamesm12.omegatrack.wiretap.BruteforceWiretap;
import me.videogamesm12.omegatrack.wiretap.DeltaWiretap;
import me.videogamesm12.omegatrack.wiretap.IWiretap;
import org.geysermc.mcprotocollib.network.event.session.ConnectedEvent;
import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent;

import java.util.Timer;

/**
 * <h1>OmegaTrack</h1>
 * <p>The home of all things related to OmegaTrack.</p>
 */
public class OmegaTrack implements ConnectListener, DisconnectListener
{
    public final Tracker tracker;
    public final IWiretap wiretap;
    public final PostgreSQLStorage storage;
    //--
    public final OTFlags flags;
    public final EpsilonBot epsilonBot;
    //--
    @Getter
    public Timer timer = null;

    public OmegaTrack(final EpsilonBot epsilonBot) throws StartFailureException
    {
        this.epsilonBot = epsilonBot;
        this.flags = OTFlags.load(this.epsilonBot);
        //--
        this.storage = new PostgreSQLStorage(this);
        this.wiretap = switch (OTConfig.INSTANCE.getWiretap().getMode())
        {
            case 0 -> new BruteforceWiretap(this);
            case 1 -> new DeltaWiretap(this);
            default -> throw new IllegalArgumentException("Unknown mode");
        };
        this.tracker = new Tracker(this);
    }

    public void start()
    {
        if (this.timer != null)
        {
            this.timer.cancel();
            this.timer = null;
        }

        this.timer = new Timer();

        this.storage.startTask();
        this.wiretap.start();
        this.tracker.start();
    }

    public void stop()
    {
        this.storage.stopTask();
        this.wiretap.stop();
        this.tracker.stop();

        if (this.timer != null)
        {
            this.timer.cancel();
            this.timer = null;
        }
    }

    @Override
    public void onConnected(ConnectedEvent event)
    {
        start();
    }

    @Override
    public void onDisconnected(DisconnectedEvent event)
    {
        stop();
    }
}
