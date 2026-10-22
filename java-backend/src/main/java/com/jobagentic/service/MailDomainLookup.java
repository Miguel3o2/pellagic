package com.jobagentic.service;

/**
 * Whether a domain is willing to receive mail. An interface so the signup rules
 * can be tested without depending on live DNS.
 */
@FunctionalInterface
public interface MailDomainLookup {

    /**
     * @return true if the domain can receive mail, or if it could not be
     *         determined — an unreachable resolver must never block a real user
     */
    boolean acceptsMail(String domain);
}
