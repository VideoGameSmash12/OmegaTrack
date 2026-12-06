package me.videogamesm12.omegatrack.command.commands;

import com.github.hhhzzzsss.epsilonbot.command.ChatSender;
import com.github.hhhzzzsss.epsilonbot.command.CommandException;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.command.AbstractOmegaTrackCommand;

public class PurgeCommand extends AbstractOmegaTrackCommand
{
    public PurgeCommand(OmegaTrack omegaTrack)
    {
        super(omegaTrack);
    }

    @Override
    public void executeChat(ChatSender sender, String args) throws CommandException
    {
        omegaTrack.wiretap.purge();
        sender.getBot().sendResponse("Done.", sender.getUuid().toString());
    }

    @Override
    public String getName()
    {
        return "purge";
    }

    @Override
    public String[] getSyntax()
    {
        return new String[0];
    }

    @Override
    public String getDescription()
    {
        return "Purge all linked entries.";
    }

    @Override
    public int getDefaultPermission()
    {
        return 2;
    }
}
