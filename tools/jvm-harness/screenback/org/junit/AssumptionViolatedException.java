package org.junit;

/** Stand-in: the harness has no JUnit. */
public class AssumptionViolatedException extends RuntimeException {
    public AssumptionViolatedException(String why) { super(why); }
}
