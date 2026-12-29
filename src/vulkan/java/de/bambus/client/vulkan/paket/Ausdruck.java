package de.bambus.client.vulkan.paket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;

public abstract class Ausdruck {

	public interface Umgebung {

		double[] wert(String name);

		double geglaettet(int nummer, double ziel, double hoch, double runter);
	}

	private static final Map<String, Integer> RANG = Map.ofEntries(Map.entry("||", 1), Map.entry("&&", 2), Map.entry("|", 3), Map.entry("^", 4),
			Map.entry("&", 5), Map.entry("==", 6), Map.entry("!=", 6), Map.entry("<", 7), Map.entry(">", 7), Map.entry("<=", 7), Map.entry(">=", 7),
			Map.entry("<<", 8), Map.entry(">>", 8), Map.entry("+", 9), Map.entry("-", 9), Map.entry("*", 10), Map.entry("/", 10), Map.entry("%", 10));

	public abstract double[] werte(Umgebung u);

	public final double wert(Umgebung u) {
		return werte(u)[0];
	}

	public final boolean wahr(Umgebung u) {
		return wert(u) != 0;
	}

	public static Ausdruck lies(String text) {
		Leser l = new Leser(text);
		Ausdruck a = l.rechnung(1);
		l.luecke();
		if (l.ort < text.length()) throw new IllegalArgumentException("Unerwartet: " + text.substring(l.ort));
		return a;
	}

	private static final class Leser {
		private final String text;
		private int ort, glaettungen;

		private Leser(String text) {
			this.text = text;
		}

		private void luecke() {
			while (ort < text.length() && Character.isWhitespace(text.charAt(ort))) ort++;
		}

		private boolean nimm(char c) {
			luecke();
			if (ort >= text.length() || text.charAt(ort) != c) return false;
			ort++;
			return true;
		}

		private void erwarte(char c) {
			if (!nimm(c)) throw new IllegalArgumentException("'" + c + "' fehlt in: " + text);
		}

		private String zeichen() {
			luecke();
			if (ort + 1 < text.length() && RANG.containsKey(text.substring(ort, ort + 2))) return text.substring(ort, ort + 2);
			return ort < text.length() && RANG.containsKey(text.substring(ort, ort + 1)) ? text.substring(ort, ort + 1) : null;
		}

		private Ausdruck rechnung(int rang) {
			Ausdruck links = einzeln();
			while (true) {
				String z = zeichen();
				if (z == null || RANG.get(z) < rang) return links;
				ort += z.length();
				links = verbinde(z, links, rechnung(RANG.get(z) + 1));
			}
		}

		private Ausdruck einzeln() {
			if (nimm('-')) return rechne(einzeln(), fest(0), (a, b) -> -a);
			if (nimm('+')) return einzeln();
			if (nimm('!')) return rechne(einzeln(), fest(0), (a, b) -> a == 0 ? 1 : 0);
			if (nimm('~')) return rechne(einzeln(), fest(0), (a, b) -> ~(long) a);
			Ausdruck a;
			if (nimm('(')) {
				a = rechnung(1);
				erwarte(')');
			} else {
				a = wortOderZahl();
			}
			while (nimm('.')) {
				if (ort >= text.length()) throw new IllegalArgumentException("Unvollständig: " + text);
				char stelle = text.charAt(ort++);
				int teil = Character.isDigit(stelle) ? stelle - '0' : "xyzwrgbastpq".indexOf(stelle) % 4;
				if (teil < 0) throw new IllegalArgumentException("Unerwartet: " + text.substring(ort - 1));
				Ausdruck ganz = a;
				a = new Ausdruck() {
					@Override
					public double[] werte(Umgebung u) {
						double[] w = ganz.werte(u);
						return w.length == 16 && teil < 4 ? Arrays.copyOfRange(w, teil * 4, teil * 4 + 4) : new double[]{teil < w.length ? w[teil] : 0};
					}
				};
			}
			return a;
		}

		private Ausdruck wortOderZahl() {
			luecke();
			if (ort >= text.length()) throw new IllegalArgumentException("Unvollständig: " + text);
			int von = ort;
			char c = text.charAt(ort);
			if (Character.isDigit(c) || c == '.') return zahl();
			while (ort < text.length() && Character.isJavaIdentifierPart(text.charAt(ort))) ort++;
			if (von == ort) throw new IllegalArgumentException("Unerwartet: " + text.substring(ort));
			String name = text.substring(von, ort);
			if (!nimm('(')) return switch (name) {
				case "true" -> fest(1);
				case "false" -> fest(0);
				case "pi" -> fest(Math.PI);
				default -> name(name);
			};
			List<Ausdruck> teile = new ArrayList<>();
			if (!nimm(')')) {
				do teile.add(rechnung(1)); while (nimm(','));
				erwarte(')');
			}
			return name.equals("smooth") ? glaette(teile, --glaettungen) : funktion(name, teile);
		}

		private Ausdruck zahl() {
			int von = ort;
			if (text.startsWith("0x", ort) || text.startsWith("0X", ort)) {
				ort += 2;
				while (ort < text.length() && Character.digit(text.charAt(ort), 16) >= 0) ort++;
				return fest(Long.parseLong(text.substring(von + 2, ort), 16));
			}
			while (ort < text.length() && (Character.isDigit(text.charAt(ort)) || text.charAt(ort) == '.'
					|| ort > von && (text.charAt(ort) | 32) == 'e' || (text.charAt(ort) == '-' || text.charAt(ort) == '+') && (text.charAt(ort - 1) | 32) == 'e')) ort++;
			double d = Double.parseDouble(text.substring(von, ort));
			while (ort < text.length() && "fFuUlL".indexOf(text.charAt(ort)) >= 0) ort++;
			return fest(d);
		}
	}

	private static Ausdruck fest(double d) {
		double[] w = {d};
		return new Ausdruck() {
			@Override
			public double[] werte(Umgebung u) {
				return w;
			}
		};
	}

	private static Ausdruck name(String name) {
		return new Ausdruck() {
			@Override
			public double[] werte(Umgebung u) {
				return u.wert(name);
			}
		};
	}

	private static Ausdruck rechne(Ausdruck a, Ausdruck b, DoubleBinaryOperator f) {
		return new Ausdruck() {
			@Override
			public double[] werte(Umgebung u) {
				double[] x = a.werte(u), y = b.werte(u), aus = new double[Math.max(x.length, y.length)];
				for (int i = 0; i < aus.length; i++) aus[i] = f.applyAsDouble(x[x.length == 1 ? 0 : i], y[y.length == 1 ? 0 : Math.min(i, y.length - 1)]);
				return aus;
			}
		};
	}

	private static Ausdruck verbinde(String z, Ausdruck a, Ausdruck b) {
		return switch (z) {
			case "||" -> rechne(a, b, (x, y) -> x != 0 || y != 0 ? 1 : 0);
			case "&&" -> rechne(a, b, (x, y) -> x != 0 && y != 0 ? 1 : 0);
			case "|" -> rechne(a, b, (x, y) -> (long) x | (long) y);
			case "^" -> rechne(a, b, (x, y) -> (long) x ^ (long) y);
			case "&" -> rechne(a, b, (x, y) -> (long) x & (long) y);
			case "==" -> rechne(a, b, (x, y) -> x == y ? 1 : 0);
			case "!=" -> rechne(a, b, (x, y) -> x != y ? 1 : 0);
			case "<" -> rechne(a, b, (x, y) -> x < y ? 1 : 0);
			case ">" -> rechne(a, b, (x, y) -> x > y ? 1 : 0);
			case "<=" -> rechne(a, b, (x, y) -> x <= y ? 1 : 0);
			case ">=" -> rechne(a, b, (x, y) -> x >= y ? 1 : 0);
			case "<<" -> rechne(a, b, (x, y) -> (long) x << (long) y);
			case ">>" -> rechne(a, b, (x, y) -> (long) x >> (long) y);
			case "+" -> rechne(a, b, Double::sum);
			case "-" -> rechne(a, b, (x, y) -> x - y);
			case "*" -> rechne(a, b, (x, y) -> x * y);
			case "/" -> rechne(a, b, (x, y) -> y == 0 ? 0 : x / y);
			default -> rechne(a, b, (x, y) -> y == 0 ? 0 : x % y);
		};
	}

	private static Ausdruck glaette(List<Ausdruck> t, int ersatz) {
		boolean mitNummer = t.size() == 2 || t.size() >= 4;
		Ausdruck ziel = t.get(mitNummer ? 1 : 0), nummer = mitNummer ? t.get(0) : fest(ersatz);
		int ab = mitNummer ? 2 : 1;
		Ausdruck hoch = t.size() > ab ? t.get(ab) : fest(1), runter = t.size() > ab + 1 ? t.get(ab + 1) : hoch;
		return new Ausdruck() {
			@Override
			public double[] werte(Umgebung u) {
				return new double[]{u.geglaettet((int) nummer.wert(u), ziel.wert(u), hoch.wert(u), runter.wert(u))};
			}
		};
	}

	private static Ausdruck funktion(String name, List<Ausdruck> t) {
		return switch (name) {
			case "if" -> new Ausdruck() {
				@Override
				public double[] werte(Umgebung u) {
					int i = 0;
					for (; i + 1 < t.size(); i += 2) if (t.get(i).wahr(u)) return t.get(i + 1).werte(u);
					return i < t.size() ? t.get(i).werte(u) : new double[1];
				}
			};
			case "in" -> new Ausdruck() {
				@Override
				public double[] werte(Umgebung u) {
					double w = t.get(0).wert(u);
					for (int i = 1; i < t.size(); i++) if (t.get(i).wert(u) == w) return new double[]{1};
					return new double[1];
				}
			};
			case "vec2", "vec3", "vec4" -> new Ausdruck() {
				@Override
				public double[] werte(Umgebung u) {
					double[] aus = new double[name.charAt(3) - '0'];
					for (int i = 0; i < aus.length; i++) aus[i] = t.get(Math.min(i, t.size() - 1)).wert(u);
					return aus;
				}
			};
			case "min", "max" -> reihe(t, name.equals("min") ? Math::min : Math::max);
			case "clamp" -> rechne(rechne(t.get(0), t.get(1), Math::max), t.get(2), Math::min);
			case "between" -> verbinde("&&", verbinde(">=", t.get(0), t.get(1)), verbinde("<=", t.get(0), t.get(2)));
			case "equals" -> new Ausdruck() {
				@Override
				public double[] werte(Umgebung u) {
					return new double[]{Math.abs(t.get(0).wert(u) - t.get(1).wert(u)) <= t.get(2).wert(u) ? 1 : 0};
				}
			};
			case "pow" -> rechne(t.get(0), t.get(1), Math::pow);
			case "fmod" -> rechne(t.get(0), t.get(1), (a, b) -> b == 0 ? 0 : a - b * Math.floor(a / b));
			case "atan2" -> rechne(t.get(0), t.get(1), Math::atan2);
			case "random" -> rechne(fest(0), fest(0), (a, b) -> Math.random());
			default -> einfach(name, t.get(0));
		};
	}

	private static Ausdruck reihe(List<Ausdruck> t, DoubleBinaryOperator f) {
		Ausdruck a = t.get(0);
		for (int i = 1; i < t.size(); i++) a = rechne(a, t.get(i), f);
		return a;
	}

	private static Ausdruck einfach(String name, Ausdruck a) {
		DoubleBinaryOperator f = switch (name) {
			case "sin" -> (x, y) -> Math.sin(x);
			case "cos" -> (x, y) -> Math.cos(x);
			case "tan" -> (x, y) -> Math.tan(x);
			case "asin" -> (x, y) -> Math.asin(x);
			case "acos" -> (x, y) -> Math.acos(x);
			case "atan" -> (x, y) -> Math.atan(x);
			case "torad" -> (x, y) -> Math.toRadians(x);
			case "todeg" -> (x, y) -> Math.toDegrees(x);
			case "abs" -> (x, y) -> Math.abs(x);
			case "floor" -> (x, y) -> Math.floor(x);
			case "ceil" -> (x, y) -> Math.ceil(x);
			case "round" -> (x, y) -> Math.rint(x);
			case "frac" -> (x, y) -> x - Math.floor(x);
			case "signum" -> (x, y) -> Math.signum(x);
			case "sqrt" -> (x, y) -> Math.sqrt(Math.max(0, x));
			case "exp" -> (x, y) -> Math.exp(x);
			case "exp2" -> (x, y) -> Math.pow(2, x);
			case "exp10" -> (x, y) -> Math.pow(10, x);
			case "log" -> (x, y) -> Math.log(x);
			case "log2" -> (x, y) -> Math.log(x) / Math.log(2);
			case "log10" -> (x, y) -> Math.log10(x);
			case "float", "bool" -> (x, y) -> x;
			case "int" -> (x, y) -> (long) x;
			default -> throw new IllegalArgumentException("Unbekannte Funktion: " + name);
		};
		return rechne(a, fest(0), f);
	}
}
