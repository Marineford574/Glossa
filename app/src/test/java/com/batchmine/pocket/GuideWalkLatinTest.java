package com.batchmine.pocket;

/** The guides that only Latin has, see GuideWalk. */
public class GuideWalkLatinTest extends GuideWalk {
    public GuideWalkLatinTest() { super("Grammar", "Read", "Settings", "Words and cards"); }
    @Override String lang() { return "la"; }
}
