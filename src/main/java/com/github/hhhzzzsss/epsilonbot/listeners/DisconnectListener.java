package com.github.hhhzzzsss.epsilonbot.listeners;

import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent;

public interface DisconnectListener
{
	void onDisconnected(DisconnectedEvent packet);
}
