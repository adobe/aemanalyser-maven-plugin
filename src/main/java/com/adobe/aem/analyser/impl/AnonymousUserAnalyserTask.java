/*
  Copyright 2026 Adobe. All rights reserved.
  This file is licensed to you under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License. You may obtain a copy
  of the License at http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software distributed under
  the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR REPRESENTATIONS
  OF ANY KIND, either express or implied. See the License for the specific language
  governing permissions and limitations under the License.
*/
package com.adobe.aem.analyser.impl;

import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Locale;

import org.apache.sling.feature.Configuration;
import org.apache.sling.feature.analyser.task.AnalyserTask;
import org.apache.sling.feature.analyser.task.AnalyserTaskContext;

/**
 * Reports an error if a Sling authenticator configuration runs requests without credentials as {@code admin}.
 * <p>
 * The Sling authenticator ({@value #AUTHENTICATOR_PID}) runs every request that has no credentials as the user
 * named in {@value #ANONYMOUS_USER_PROPERTY}. If that user is {@code admin}, every anonymous visitor gets
 * administrator privileges.
 * <p>
 * The property is read the same way Felix SCR passes it to the authenticator (see {@link #toSingleString(Object)}),
 * and the user name is compared ignoring case, because user IDs are looked up case-insensitively. It is not
 * trimmed, because Sling does not trim it either. The value of {@value #ANONYMOUS_PASSWORD_PROPERTY} is never read
 * into a message.
 * <p>
 * Placeholders (for example {@code $[env:ANONYMOUS_USER]}) are not resolved, so a value that only becomes
 * {@code admin} at runtime is not detected.
 * <p>
 * The task runs on the user (customer) features. Each of these features is one run mode (for example
 * {@code author} or {@code publish.prod}) with the customer configurations of that run mode already merged, so
 * there is at most one authenticator configuration per feature.
 */
public class AnonymousUserAnalyserTask implements AnalyserTask {

    /** PID of the Sling authenticator configuration (still used by Sling Auth Core, for compatibility). */
    static final String AUTHENTICATOR_PID = "org.apache.sling.engine.impl.auth.SlingAuthenticator";

    /** Name of the user that requests without credentials are executed as. */
    static final String ANONYMOUS_USER_PROPERTY = "sling.auth.anonymous.user";

    /** Password used to log the anonymous user in. Only mentioned in the message, its value is never read. */
    static final String ANONYMOUS_PASSWORD_PROPERTY = "sling.auth.anonymous.password";

    /** The user that must never be used for requests without credentials, in lower case. */
    static final String FORBIDDEN_ANONYMOUS_USER = "admin";

    @Override
    public String getId() {
        return "aem-anonymous-user";
    }

    @Override
    public String getName() {
        return "AEM Anonymous User Analyser";
    }

    @Override
    public void execute(final AnalyserTaskContext context) throws Exception {
        for (final Configuration cfg : context.getFeature().getConfigurations()) {
            // only the authenticator configuration is relevant; a factory configuration has the PID
            // "<factory PID>~<name>", so it never matches
            if (!AUTHENTICATOR_PID.equals(cfg.getPid())) {
                continue;
            }
            // the user name as the authenticator receives it, e.g. the first element of an array
            final String anonymousUser = toSingleString(cfg.getConfigurationProperties().get(ANONYMOUS_USER_PROPERTY));
            if (isForbiddenUser(anonymousUser)) {
                // only the user name is part of the message, never the password
                context.reportConfigurationError(cfg, "Property '" + ANONYMOUS_USER_PROPERTY + "' is set to '"
                        + anonymousUser + "'. Requests without credentials would get administrator privileges. Remove '"
                        + ANONYMOUS_USER_PROPERTY + "' and '" + ANONYMOUS_PASSWORD_PROPERTY
                        + "' or use a user without administrator privileges.");
            }
        }
    }

    /**
     * Checks a configured anonymous user name.
     *
     * @param userName the configured anonymous user, as returned by {@link #toSingleString(Object)}
     * @return {@code true} if it names the forbidden user, ignoring case but not surrounding spaces (Sling does not
     *         trim the value either)
     */
    static boolean isForbiddenUser(final String userName) {
        return userName != null && FORBIDDEN_ANONYMOUS_USER.equals(userName.toLowerCase(Locale.ENGLISH));
    }

    /**
     * Converts a configuration value to the single String a component gets for a String property, the same way
     * Felix SCR does ({@code Coercions.coerceToString}, see
     * <a href="https://github.com/apache/felix-dev/blob/c5a6412f5e0fe183d0c5820ce88389a75c36f6aa/scr/src/main/java/org/apache/felix/scr/impl/helper/Coercions.java#L453-L464">Coercions.java</a>):
     * <ul>
     * <li>an array or a collection is replaced by its first element, or {@code null} if it is empty;</li>
     * <li>a String is returned as it is;</li>
     * <li>any other value is converted with {@code toString()}.</li>
     * </ul>
     *
     * @param value the raw configuration value, may be {@code null}
     * @return the String value, or {@code null} if there is none
     */
    static String toSingleString(final Object value) {
        Object single = value;
        if (single instanceof Collection) {
            final Collection<?> collection = (Collection<?>) single;
            single = collection.isEmpty() ? null : collection.iterator().next();
        } else if (single != null && single.getClass().isArray()) {
            single = Array.getLength(single) == 0 ? null : Array.get(single, 0);
        }
        if (single == null) {
            return null;
        }
        return single instanceof String ? (String) single : single.toString();
    }
}
