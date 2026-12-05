package com.daypulse.core;

/**
 * Contract implemented by workspaces that contribute a section to the Daily Life Digest.
 */
public interface DigestContributor {

    DigestSection toDigestSection();
}
