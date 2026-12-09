package com.clanbingo;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** A read-only snapshot of everything the panel shows. Built by the plugin, drawn on the Swing thread. */
@Data
class BingoView
{
	private Board board;
	private List<Standings.TeamResult> teams = new ArrayList<>();
	/** The team whose board is on screen. */
	private Standings.TeamResult shown;
	/** Your team key, or null if you haven't joined one. */
	private String myTeam;
	private String me;
	private boolean live;
	private boolean host;
	private boolean canEdit;
	private String status;
	private boolean statusError;
	private long now;
	private int wildcardsLeft;
	private List<Pending> pending = new ArrayList<>();

	/** A square someone ticked by hand, waiting for the host. */
	@Data
	static class Pending
	{
		private String teamKey;
		private String teamName;
		private Standings.Square square;
	}
}
