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
 * The user name is compared ignoring case and surrounding spaces, because user IDs are looked up
 * case-insensitively. The value of {@value #ANONYMOUS_PASSWORD_PROPERTY} is never read into a message.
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
            final Object anonymousUser = cfg.getConfigurationProperties().get(ANONYMOUS_USER_PROPERTY);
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
     * @param value the configured anonymous user; only a String can name a user, other types are ignored
     * @return {@code true} if it names the forbidden user, ignoring case and surrounding spaces
     */
    static boolean isForbiddenUser(final Object value) {
        if (!(value instanceof String)) {
            return false;
        }
        final String userName = ((String) value).trim().toLowerCase(Locale.ENGLISH);
        return FORBIDDEN_ANONYMOUS_USER.equals(userName);
    }
}
