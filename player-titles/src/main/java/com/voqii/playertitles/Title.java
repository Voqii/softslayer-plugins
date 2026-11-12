package com.voqii.playertitles;

/** earn = a PlaceholderAPI placeholder that gives a number; the title is granted automatically once it reaches atLeast. */
public record Title(String id, String display, String description, boolean unique, boolean hidden, String earn, double atLeast) {
    public Title withDisplay(String v) { return new Title(id, v, description, unique, hidden, earn, atLeast); }
    public Title withDescription(String v) { return new Title(id, display, v, unique, hidden, earn, atLeast); }
    public Title withUnique(boolean v) { return new Title(id, display, description, v, hidden, earn, atLeast); }
    public Title withHidden(boolean v) { return new Title(id, display, description, unique, v, earn, atLeast); }
    public Title withEarn(String placeholder, double min) { return new Title(id, display, description, unique, hidden, placeholder, min); }
    public boolean earnable() { return earn != null && !unique; }
}
