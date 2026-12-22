package com.nexora.audit.service;

import java.util.Collection;
import java.util.Map;

/** What the audit trail needs to know about people. The identity module implements it. */
public interface AuditActor {

    /** The id of whoever is calling; fails when nobody is logged in. */
    long requireId();

    Map<Long, String> emails(Collection<Long> ids);
}
