package com.aexm.colonynations.capital.gen;

/** Capitals Phase 7 (design 15.21): a generator step that cannot go on (Python's ValueError in tools/capitalgen). */
public final class GenException extends RuntimeException
{
    public GenException(final String message)
    {
        super(message);
    }
}
