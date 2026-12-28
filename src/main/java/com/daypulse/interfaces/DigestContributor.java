package com.daypulse.interfaces;

import com.daypulse.model.DigestSection;

/**
 * Contract implemented by workspaces that contribute a section to the Daily Life Digest.
 */
public interface DigestContributor {

    DigestSection toDigestSection();
}
