package com.clanbingo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import javax.swing.JComponent;
import net.runelite.client.ui.FontManager;

/** One square of the board: a game picture, a coloured background and a short label underneath. */
class SquareCell extends JComponent
{
	private final Image image;
	private final Color background;
	private final Color border;
	private final String label;
	private final boolean dim;
	private final boolean dashed;

	SquareCell(Image image, Color background, Color border, String label, boolean dim, boolean dashed)
	{
		this.image = image;
		this.background = background;
		this.border = border;
		this.label = label;
		this.dim = dim;
		this.dashed = dashed;
		setFont(FontManager.getRunescapeSmallFont());
		setPreferredSize(new Dimension(40, 40));
	}

	@Override
	protected void paintComponent(Graphics g0)
	{
		Graphics2D g = (Graphics2D) g0.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int w = getWidth();
		int h = getHeight();
		g.setColor(background);
		g.fillRoundRect(0, 0, w, h, 6, 6);

		if (image != null)
		{
			int iw = image.getWidth(null);
			int ih = image.getHeight(null);
			if (iw > 0 && ih > 0)
			{
				double scale = Math.min(2.0, Math.min((w - 4) / (double) iw, (h - 10) / (double) ih));
				int dw = (int) (iw * scale);
				int dh = (int) (ih * scale);
				if (dim)
				{
					g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.45f));
				}
				g.drawImage(image, (w - dw) / 2, Math.max(1, (h - 10 - dh) / 2), dw, dh, null);
				g.setComposite(java.awt.AlphaComposite.SrcOver);
			}
		}

		if (label != null && !label.isEmpty())
		{
			g.setFont(getFont());
			FontMetrics fm = g.getFontMetrics();
			int tx = (w - fm.stringWidth(label)) / 2;
			int ty = h - 3;
			g.setColor(Color.BLACK);
			g.drawString(label, tx + 1, ty + 1);
			g.setColor(Color.WHITE);
			g.drawString(label, tx, ty);
		}

		g.setColor(border);
		if (dashed)
		{
			g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{4f, 3f}, 0f));
		}
		else
		{
			g.setStroke(new BasicStroke(1.5f));
		}
		g.drawRoundRect(1, 1, w - 3, h - 3, 6, 6);
		g.dispose();
	}
}
