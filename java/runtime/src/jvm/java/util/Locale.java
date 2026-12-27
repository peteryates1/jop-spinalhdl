// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.util;

/**
 * A language and a country, for the methods that ask for one (status item 224). JOP
 * formats numbers and changes case in one way, that of Locale.ROOT, whichever it is
 * given: it has no tables of how the languages differ.
 */
public final class Locale implements Cloneable, java.io.Serializable {

	private static final long serialVersionUID = 9149081749638150636L;

	public static final Locale ENGLISH = new Locale("en");
	public static final Locale FRENCH = new Locale("fr");
	public static final Locale GERMAN = new Locale("de");
	public static final Locale US = new Locale("en", "US");
	public static final Locale UK = new Locale("en", "GB");
	public static final Locale FRANCE = new Locale("fr", "FR");
	public static final Locale GERMANY = new Locale("de", "DE");
	public static final Locale ITALIAN = new Locale("it");
	public static final Locale ITALY = new Locale("it", "IT");
	public static final Locale CANADA = new Locale("en", "CA");
	public static final Locale ROOT = new Locale("");

	private static Locale standard = US;

	private final String language;
	private final String country;

	public Locale(String language) {
		this(language, "");
	}

	public Locale(String language, String country) {
		this.language = language.toLowerCase();
		this.country = country.toUpperCase();
	}

	public static Locale getDefault() {
		return standard;
	}

	public static synchronized void setDefault(Locale newLocale) {
		if (newLocale == null) throw new NullPointerException("Can't set default locale to NULL");
		standard = newLocale;
	}

	public String getLanguage() {
		return language;
	}

	public String getCountry() {
		return country;
	}

	public String toLanguageTag() {
		return language.isEmpty() ? "und" : country.isEmpty() ? language : language + "-" + country;
	}

	public Object clone() {
		return this;
	}

	public int hashCode() {
		return language.hashCode() * 31 + country.hashCode();
	}

	public boolean equals(Object o) {
		return o instanceof Locale && ((Locale) o).language.equals(language) && ((Locale) o).country.equals(country);
	}

	public String toString() {
		return country.isEmpty() ? language : language + "_" + country;
	}
}
