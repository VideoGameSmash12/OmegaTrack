package com.github.hhhzzzsss.epsilonbot;

import com.github.hhhzzzsss.epsilonbot.command.CommandList;
import com.github.hhhzzzsss.epsilonbot.command.commands.*;
import com.github.hhhzzzsss.epsilonbot.listeners.ConnectListener;
import com.github.hhhzzzsss.epsilonbot.listeners.DisconnectListener;
import com.github.hhhzzzsss.epsilonbot.listeners.PacketListener;
import com.github.hhhzzzsss.epsilonbot.listeners.TickListener;
import com.github.hhhzzzsss.epsilonbot.modules.*;
import com.github.hhhzzzsss.epsilonbot.util.Auth;
import com.github.hhhzzzsss.epsilonbot.util.ChatUtils;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.command.commands.*;
import me.videogamesm12.omegatrack.exception.StartFailureException;
import org.geysermc.mcprotocollib.network.ClientSession;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.ConnectedEvent;
import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.factory.ClientNetworkSessionFactory;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.login.clientbound.ClientboundLoginFinishedPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class EpsilonBot {
	// OmegaTrack start - Add SLF4J logger
	@Getter private static final Logger logger = LoggerFactory.getLogger("OmegaTrack");
	// OmegaTrack stop

	@Getter @Setter private String username;
	@Getter @Setter private UUID uuid;
	@Getter private final String host;
	@Getter private final int port;
	@Getter private ClientSession session = null;
	@Getter private boolean running = true;
	@Getter private boolean loggedIn = false;
	@Getter @Setter private boolean autoRelog = true;
	
	@Getter private ScheduledExecutorService executor = Executors.newScheduledThreadPool(1);
	private ArrayList<PacketListener> packetListeners = new ArrayList<>();
	private ArrayList<TickListener> tickListeners = new ArrayList<>();
	private ArrayList<DisconnectListener> disconnectListeners = new ArrayList<>();
	private ArrayList<ConnectListener> connectListeners = new ArrayList<>();
	private Queue<Packet> packetQueue = new ConcurrentLinkedQueue<>();

	@Getter protected ChatLogger chatLogger = new ChatLogger(this);
	@Getter protected ChatQueue chatQueue = new ChatQueue(this);
	@Getter protected StateManager stateManager = new StateManager(this);
	@Getter protected CommandList commandList = new CommandList();
	@Getter protected ChatCommandHandler chatCommandHandler = new ChatCommandHandler(this, commandList);
	@Getter protected PlayerListTracker playerListTracker = new PlayerListTracker();

	// OmegaTrack start - Necessary hooks to be able to get the bot instance anytime
	public OmegaTrack omegaTrack;
	// OmegaTrack stop

	public EpsilonBot()
	{
		this.host = Config.getConfig().getHost();
		this.port = Config.getConfig().getPort();
		try
		{
			this.omegaTrack = new OmegaTrack(this);
		}
		catch (StartFailureException ex)
		{
			logger.error("Failed to start OmegaTrack", ex);
		}
		loadCommands();
	}
	
	public void start()
	{
		getListeners();
		scheduleTicking();
		connect();
	}
	
	private void connect()
	{
		MinecraftProtocol protocol;
		try {
			protocol = Auth.login(Config.getConfig().getUsername());
			logger.info("Successfully authenticated user.");
		} catch (Throwable ex) {
			logger.info("Failed to authenticate user", ex);
			Main.restartBot();
			return;
		}
		session = ClientNetworkSessionFactory.factory()
				.setAddress(host, port)
				.setProtocol(protocol)
				.create();
		session.addListener(new SessionAdapter() {
			@Override
            public synchronized void packetReceived(Session session, Packet packet) {
				packetQueue.add(packet);
			}

			@Override
			public void connected(ConnectedEvent event)
			{
				executor.submit(() -> {
					//FastThreadLocal.removeAll();
					processConnect(event);
				});
			}

			@Override
		    public void disconnected(DisconnectedEvent event) {
				//FastThreadLocal.removeAll();
				executor.submit(() -> {
					//FastThreadLocal.removeAll();
					processDisconnect(event);
				});
		    }
		});
		session.connect();
	}

	// loop through the fields of the class and all of its superclasses up until the Bot class
	private void getListeners()
	{
		Class<?> c = this.getClass();
		do
		{
			for (Field field : c.getDeclaredFields())
			{
				field.setAccessible(true);
				Object value;
				try
				{
					value = field.get(this);
				}
				catch (IllegalArgumentException | IllegalAccessException ex)
				{
					logger.error("Error when accessing field: {}", field.getName(), ex);
					continue;
				}
				field.setAccessible(false);
				
				if (value instanceof PacketListener)
				{
					packetListeners.add((PacketListener) value);
				}
				if (value instanceof TickListener)
				{
					tickListeners.add((TickListener) value);
				}
				if (value instanceof DisconnectListener)
				{
					disconnectListeners.add((DisconnectListener) value);
				}
				if (value instanceof ConnectListener connectListener)
				{
					connectListeners.add(connectListener);
				}
			}
			c = c.getSuperclass();
		} while (EpsilonBot.class.isAssignableFrom(c));
	}
	
	private void scheduleTicking()
	{
		executor.scheduleAtFixedRate(() ->
		{
			try
			{
				processTick();
			}
			catch (Throwable ex)
			{
				logger.error("Tick failed", ex);
			}
		}, 0, 50, TimeUnit.MILLISECONDS);
	}

	// Packets are processed at the beginning of ticks
	private void processTick()
	{
		int queueLength = packetQueue.size();
		for (int i=0; i<queueLength; i++)
		{
			processPacket(packetQueue.poll());
		}
		
		if (loggedIn)
		{
			for (TickListener listener : tickListeners)
			{
				try
				{
					listener.onTick();
				}
				catch (Throwable ex)
				{
					logger.error("Tick listener threw an exception", ex);
				}
			}
		}
	}
	
	public interface PacketFuture
	{
		boolean onPacket(Packet p);
	}
	
	@AllArgsConstructor
	private class ExpirablePacketFuture implements PacketFuture
	{
		private PacketFuture future;
		private long expiration;

		@Override
		public boolean onPacket(Packet packet)
		{
			if (System.currentTimeMillis() < expiration)
			{
				return future.onPacket(packet);
			}
			else
			{
				return false;
			}
		}
	}
	
	public List<PacketFuture> packetFutures = new LinkedList<>();

	private void processPacket(Packet packet)
	{
		if (packet instanceof ClientboundLoginFinishedPacket login)
		{
			uuid = login.getProfile().getId();
		}
		else if (packet instanceof ClientboundLoginPacket)
		{
			loggedIn = true;
		}

		for (PacketListener listener : packetListeners)
		{
			try
			{
				listener.onPacket(packet);
			}
			catch (Exception ex)
			{
				logger.error("Packet listener threw an exception", ex);
			}
		}
		synchronized (packetFutures)
		{
			Iterator<PacketFuture> itr = packetFutures.iterator();
			while (itr.hasNext())
			{
				PacketFuture future = itr.next();
				if (future.onPacket(packet))
				{
					itr.remove();
				}
			}
		}
	}

	private void processConnect(ConnectedEvent event)
	{
		for (ConnectListener listener : connectListeners)
		{
			try
			{
				listener.onConnected(event);
			}
			catch (Exception ex)
			{
				logger.error("Connection listener threw an exception", ex);
			}
		}
	}
	
	private void processDisconnect(DisconnectedEvent event)
	{
		loggedIn = false;

		for (DisconnectListener listener : disconnectListeners)
		{
			try
			{
				listener.onDisconnected(event);
			}
			catch (Exception ex)
			{
				logger.error("Disconnection listener threw an exception", ex);
			}
		}
		
		if (autoRelog)
		{
			String reason = ChatUtils.getFullText(event.getReason());

			if (reason.contains("Wait 5 seconds before connecting, thanks! :)") || reason.contains("Connection throttled! Please wait before reconnecting."))
			{
				executor.schedule(this::connect, 5, TimeUnit.SECONDS);
			}
			else
			{
				executor.schedule(this::connect, 1, TimeUnit.SECONDS);
			}
		}
		else
		{
			stop();
		}
	}
	
	/**
	 * A thread-safe way to schedule a task that waits for a certain packet event before running.
	 * 
	 * @param future The packet to schedule
	 */
	public void schedulePacketFuture(PacketFuture future)
	{
		synchronized (packetFutures)
		{
			packetFutures.add(future);
		}
	}
	
	/**
	 * A thread-safe way to schedule a task that waits for a certain packet event before running.
	 * 
	 * @param future The packet to schedule
	 */
	public void schedulePacketFuture(PacketFuture future, long timeout)
	{
		synchronized (packetFutures)
		{
			packetFutures.add(new ExpirablePacketFuture(future, timeout));
		}
	}
	
	public void sendPacket(Packet packet)
	{
		session.send(packet);
	}
	
	public void sendChat(String chat)
	{
		chatQueue.sendChat(chat);
	}
	
	public void sendChatAsync(String chat)
	{
		executor.submit(() -> sendChat(chat));
	}

	public void sendChat(String chat, String format)
	{
		chatQueue.sendChat(chat, format);
	}

	public void sendChatAsync(String chat, String format)
	{
		executor.submit(() -> sendChat(chat, format));
	}
	
	public void sendCommand(String command)
	{
		chatQueue.sendCommand(command);
	}
	
	public void sendChatInstantly(String chat)
	{
		// TODO: Support chat signatures
		sendPacket(new ServerboundChatPacket(chat, System.currentTimeMillis(), 0, null, 0, new BitSet(), 0));
	}
	
	public void stop()
	{
		running = false;
		autoRelog = false;
		try
		{
			session.disconnect("bye");
		}
		catch (Exception ex)
		{
			logger.error("Failed to disconnect", ex);
		}

		// OmegaTrack start - save what we have!
		if (this.omegaTrack != null) this.omegaTrack.stop();
		// OmegaTrack stop
		executor.shutdownNow();
	}

	public void sendMsg(String message, String targetPlayer)
	{
		chatQueue.sendMsg(message, targetPlayer);
	}

	public void sendResponse(String message, String targetPlayer)
	{
		if (targetPlayer == null) {
			sendChat(message);
		} else {
			sendMsg(message, targetPlayer);
		}
	}
	
	public void relog()
	{
		try
		{
			session.disconnect("bye");
		}
		catch (Exception ex)
		{
			logger.error("Failed to relog", ex);
		}
	}
	
	public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException
	{
		return executor.awaitTermination(timeout, unit);
	}
	
	public String toString()
	{
		return String.format("%s (%s|%s:%d)", this.getClass().getName(), username, host, port);
	}

	private void loadCommands()
	{
		commandList.add(new HelpCommand(this));
		commandList.add(new CreatorCommand(this));

		commandList.add(new TestCommand(this));

		commandList.add(new AddStaffCommand(this));
		commandList.add(new RemoveStaffCommand(this));
		commandList.add(new ListStaffCommand(this));
		commandList.add(new BlacklistCommand(this));
		commandList.add(new UnblacklistCommand(this));

		commandList.add(new RestartCommand(this));
		commandList.add(new StopCommand(this));

		// OmegaTrack start - Command hooks
		if (this.omegaTrack != null)
		{
			commandList.add(new PurgeCommand(this.omegaTrack));
			commandList.add(new ResetCommand(this.omegaTrack));
			commandList.add(new OptInCommand(this.omegaTrack));
			commandList.add(new OptOutCommand(this.omegaTrack));
			commandList.add(new WTCommand(this.omegaTrack));
			commandList.add(new SetOffsetCommand(this.omegaTrack));
			commandList.add(new OmegaTrackCommand()); // This one doesn't depend on OmegaTrack, so it is just a regular Epsilon ChatCommand
			commandList.add(new LinkedCommand(this.omegaTrack));
			commandList.add(new LinkCommand(this.omegaTrack));
			commandList.add(new UnlinkCommand(this.omegaTrack));
		}
		// OmegaTrack stop

		commandList.loadPermissionsFromFile();
		commandList.savePermissionsToFile();
	}
}
