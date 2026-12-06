package me.videogamesm12.omegatrack.command.commands;

import com.github.hhhzzzsss.epsilonbot.command.ChatSender;
import com.github.hhhzzzsss.epsilonbot.command.CommandException;
import me.videogamesm12.omegatrack.OmegaTrack;
import me.videogamesm12.omegatrack.command.AbstractOmegaTrackCommand;
import me.videogamesm12.omegatrack.wiretap.IWiretap;

public class WTCommand extends AbstractOmegaTrackCommand
{
    public WTCommand(final OmegaTrack omegaTrack)
    {
        super(omegaTrack);
    }

    @Override
    public void executeChat(ChatSender sender, String args) throws CommandException
    {
        final IWiretap wiretap = omegaTrack.wiretap;
        sender.getBot().sendResponse(wiretap.getClass().getSimpleName() + ": " + wiretap,
                sender.getUuid().toString());
        sender.getBot().sendResponse(this.omegaTrack.wiretap.ids().size() + " player(s) have been indexed.",
                sender.getUuid().toString());
    }

    @Override
    public String getName()
    {
        return "wiretap";
    }

    @Override
    public String[] getSyntax()
    {
        return new String[0];
    }

    @Override
    public String getDescription()
    {
        return "Get the status of the Wiretap.";
    }

    @Override
    public int getDefaultPermission()
    {
        return 1;
    }
}
