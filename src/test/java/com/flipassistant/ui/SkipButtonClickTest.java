package com.flipassistant.ui;

import org.junit.Test;

import javax.swing.JLabel;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

/** The card repaints every tick, so a click is press + release, often a pixel or two apart: AWT sends no mouseClicked then. */
public class SkipButtonClickTest
{
	private static JLabel button(AtomicInteger fired)
	{
		JLabel b = UIUtilities.buildButton(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "Skip", fired::incrementAndGet);
		b.setSize(24, 24);
		return b;
	}

	private static void send(JLabel b, int id, int x, int y)
	{
		MouseEvent e = new MouseEvent(b, id, 0L, MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1);
		for (MouseListener l : b.getMouseListeners())
		{
			if (id == MouseEvent.MOUSE_PRESSED)
			{
				l.mousePressed(e);
			}
			else if (id == MouseEvent.MOUSE_RELEASED)
			{
				l.mouseReleased(e);
			}
		}
	}

	@Test
	public void firesOnPressAndDriftedRelease()
	{
		AtomicInteger fired = new AtomicInteger();
		JLabel b = button(fired);
		send(b, MouseEvent.MOUSE_PRESSED, 10, 10);
		send(b, MouseEvent.MOUSE_RELEASED, 13, 12); // drifted: no mouseClicked would follow
		assertEquals(1, fired.get());
	}

	@Test
	public void doesNotFireWhenReleasedFarAwayOrWithoutPress()
	{
		AtomicInteger fired = new AtomicInteger();
		JLabel b = button(fired);
		send(b, MouseEvent.MOUSE_PRESSED, 10, 10);
		send(b, MouseEvent.MOUSE_RELEASED, 200, 10);
		send(b, MouseEvent.MOUSE_RELEASED, 10, 10); // release with no press
		assertEquals(0, fired.get());
	}
}
