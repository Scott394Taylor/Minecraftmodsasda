package com.aexm.demo;

public class Tricky {
    // an open brace { in a comment, and a paren (
    /* another { [ ( in a block comment */
    static final String A = "}{)(\"";
    static final char B = '{';
    static final char C = '\'';
    static final String D = """
        { ( [ "quoted" \"""
        """;
    int f() {
        return A.length() + B + C + D.length();
    }
}
