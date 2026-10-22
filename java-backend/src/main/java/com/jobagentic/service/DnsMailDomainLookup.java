package com.jobagentic.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.Hashtable;

/**
 * Asks DNS whether a domain can receive mail.
 *
 * <p>A domain that can take mail either publishes MX records or, less commonly,
 * relies on its A record. If neither exists, nothing is going to deliver there
 * and the address is almost certainly a typo or invented.
 *
 * <p>Three outcomes, deliberately distinct:
 *
 * <ul>
 *   <li>records found — the domain is real</li>
 *   <li>{@link NameNotFoundException} — the domain does not exist at all</li>
 *   <li>any other DNS failure — unknown, so this reports {@code true} and leaves
 *       the decision to the verification code. A resolver being down must not
 *       stop people signing up.</li>
 * </ul>
 */
@Component
public class DnsMailDomainLookup implements MailDomainLookup {

    private static final Logger logger = LoggerFactory.getLogger(DnsMailDomainLookup.class);

    @Override
    public boolean acceptsMail(String domain) {
        try {
            if (hasRecord(domain, "MX")) {
                return true;
            }
            // RFC 5321 allows a domain to receive mail on its A record alone.
            return hasRecord(domain, "A");
        } catch (NameNotFoundException e) {
            return false;
        } catch (NamingException e) {
            logger.warn("Could not check mail records for {} ({}); allowing it and relying on the "
                + "verification code.", domain, e.getMessage());
            return true;
        }
    }

    private boolean hasRecord(String domain, String type) throws NamingException {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
        // Keep a bad resolver from turning sign-up into a long wait.
        environment.put("com.sun.jndi.dns.timeout.initial", "2000");
        environment.put("com.sun.jndi.dns.timeout.retries", "1");

        DirContext context = new InitialDirContext(environment);
        try {
            Attributes attributes = context.getAttributes("dns:/" + domain, new String[] { type });
            return attributes.get(type) != null;
        } finally {
            try {
                context.close();
            } catch (NamingException ignored) {
                // The lookup result is what matters; a failed close changes nothing.
            }
        }
    }
}
