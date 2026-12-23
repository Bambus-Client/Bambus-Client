package de.bambus.launcher;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * Grundlage der kleinen Fenster im Bambus-Look (Meldungen, Farbmischer, Dateiauswahl): ohne Rahmen des
 * Betriebssystems, oben verschiebbar, ESC schließt, Enter bestätigt.
 */
abstract class BambusFenster extends JDialog {

	/** Abstand des Inhalts zum Rand und Grundlinie der Titelzeile. */
	static final int RAND = 32, TITEL_Y = 38;

	final JPanel flaeche = new JPanel(null) {
		@Override protected void paintComponent(Graphics gr) {
			Graphics2D g = NeonUI.glatt(gr);
			zeichneRahmen(g);
			zeichne(g);
			g.dispose();
		}
	};
	Color farbe = NeonUI.NEON;
	private final String titel;
	private Point zieh;
	/** Bauteil, in dem man nach dem Öffnen sofort tippen kann. */
	JComponent zuerst;

	/** titel ist schon übersetzt. */
	BambusFenster(Component eltern, String titel) {
		super(fenster(eltern), titel, ModalityType.APPLICATION_MODAL);
		this.titel = titel;
		setUndecorated(true);
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);
		setContentPane(flaeche);
		MouseAdapter m = new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) { zieh = e.getY() < 60 ? e.getPoint() : null; }
			@Override public void mouseDragged(MouseEvent e) {
				if (zieh != null) setLocation(e.getXOnScreen() - zieh.x, e.getYOnScreen() - zieh.y);
			}
		};
		flaeche.addMouseListener(m);
		flaeche.addMouseMotionListener(m);
		taste(KeyEvent.VK_ESCAPE, this::dispose);
		taste(KeyEvent.VK_ENTER, this::bestaetigt);
	}

	private static Window fenster(Component c) {
		return c == null || c instanceof Window ? (Window) c : SwingUtilities.getWindowAncestor(c);
	}

	/** Enter wurde gedrückt. */
	abstract void bestaetigt();

	/** Zeichnet den Inhalt unter den Bauteilen. */
	void zeichne(Graphics2D g) {}

	/** Setzt Größe, Schließen-Knopf und Lage über dem Elternfenster und zeigt das Fenster, bis es zu ist. */
	final void oeffne(int b, int h) {
		setSize(b, h);
		NeonUI.UmrissKnopf zu = new NeonUI.UmrissKnopf("✕", NeonUI.GRAU);
		zu.setBounds(b - 54, 16, 38, 32);
		zu.addActionListener(e -> dispose());
		flaeche.add(zu);
		setLocationRelativeTo(getOwner());
		addWindowListener(new WindowAdapter() {
			@Override public void windowOpened(WindowEvent e) { if (zuerst != null) zuerst.requestFocusInWindow(); }
		});
		setVisible(true);
	}

	final void taste(int taste, Runnable r) {
		getRootPane().registerKeyboardAction(e -> r.run(), KeyStroke.getKeyStroke(taste, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
	}

	final NeonUI.UmrissKnopf knopf(String text, Color f, int x, int y, int b, Runnable r) {
		NeonUI.UmrissKnopf k = new NeonUI.UmrissKnopf(text, f);
		k.setBounds(x, y, b, 38);
		k.addActionListener(e -> r.run());
		flaeche.add(k);
		return k;
	}

	/** Eingabefeld in den Farben des Launchers. */
	static JTextField feld(String text) {
		JTextField t = new JTextField(text);
		t.setFont(NeonUI.normal(14));
		t.setForeground(NeonUI.TEXT);
		t.setCaretColor(NeonUI.NEON);
		t.setBackground(NeonUI.FELD);
		t.setSelectionColor(NeonUI.alpha(NeonUI.NEON, 90));
		t.setSelectedTextColor(NeonUI.TEXT);
		t.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(NeonUI.LINIE),
				BorderFactory.createEmptyBorder(0, 10, 0, 10)));
		return t;
	}

	private void zeichneRahmen(Graphics2D g) {
		int b = getWidth(), h = getHeight();
		g.setColor(NeonUI.HG);
		g.fillRect(0, 0, b, h);
		NeonUI.gitter(g, 0, 0, b, h, 24, NeonUI.alpha(farbe, 8));
		NeonUI.leuchten(g, new RoundRectangle2D.Float(1, 1, b - 3, h - 3, 18, 18), farbe, 2);
		g.setFont(NeonUI.mono(12));
		g.setColor(farbe);
		g.drawString(NeonUI.passend(g, "● " + titel.toUpperCase(), b - RAND - 70), RAND, TITEL_Y);
	}
}
