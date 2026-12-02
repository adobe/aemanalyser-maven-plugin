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

import static org.apache.jackrabbit.oak.spi.security.authorization.permission.PermissionConstants.PARAM_ADMINISTRATIVE_PRINCIPALS;
import static org.apache.jackrabbit.oak.spi.security.user.UserConstants.DEFAULT_ANONYMOUS_ID;
import static org.apache.jackrabbit.oak.spi.security.user.UserConstants.PARAM_ANONYMOUS_ID;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.apache.jackrabbit.oak.spi.security.principal.EveryonePrincipal;
import org.apache.sling.feature.Configuration;
import org.apache.sling.feature.Feature;
import org.apache.sling.feature.analyser.task.AnalyserTask;
import org.apache.sling.feature.analyser.task.AnalyserTaskContext;

/**
 * Reports an error if an Oak authorization configuration makes the anonymous principal or the everyone principal
 * an administrator.
 * <p>
 * Oak grants full permissions on the whole repository to every principal listed in
 * {@code administrativePrincipals} of {@value #AUTHORIZATION_PID}. Two principals must never be listed there:
 * <ul>
 * <li>{@code everyone}: every session, including the one of requests without credentials, has this principal.</li>
 * <li>The anonymous principal: the session of requests without credentials. Its name is the value of
 * {@code anonymousId} in {@value #USER_PID}, or {@code anonymous} if that is not set. Like in Oak, an explicitly
 * empty value is used as it is.</li>
 * </ul>
 * Placeholders (for example {@code $[env:NAME]}) in {@code administrativePrincipals} or {@code anonymousId} are not
 * resolved, so the values they resolve to at runtime are not checked.
 * <p>
 * The match is exact, like Oak's own check, which compares principal names with {@code Set.contains}:
 * {@code "Anonymous"} or {@code " everyone"} do not grant anything and are not reported.
 * <p>
 * The task runs on the user (customer) features. Each of these features is one run mode (for example
 * {@code author} or {@code publish.prod}) with the customer configurations of that run mode already merged, so
 * the anonymous ID is read from the same feature that contains the authorization configuration.
 * <p>
 * Configurations are matched by their exact PID. A factory configuration has the PID
 * {@code "<factory PID>~<name>"}, so it never matches.
 */
public class AdministrativePrincipalsAnalyserTask implements AnalyserTask {

    /** PID of the Oak authorization configuration. Oak has no public constant for it. */
    static final String AUTHORIZATION_PID = "org.apache.jackrabbit.oak.security.authorization.AuthorizationConfigurationImpl";

    /** PID of the Oak user configuration, which may change the name of the anonymous user. */
    static final String USER_PID = "org.apache.jackrabbit.oak.security.user.UserConfigurationImpl";

    @Override
    public String getId() {
        return "aem-administrative-principals";
    }

    @Override
    public String getName() {
        return "AEM Administrative Principals Analyser";
    }

    @Override
    public void execute(final AnalyserTaskContext context) throws Exception {
        final Feature feature = context.getFeature();
        final Set<String> forbiddenPrincipals = getForbiddenPrincipals(feature);

        for (final Configuration cfg : feature.getConfigurations()) {
            if (!AUTHORIZATION_PID.equals(cfg.getPid())) {
                continue;
            }
            // keep only the configured principals which are forbidden, in the order they were configured
            final Set<String> found = new LinkedHashSet<>(
                    toStrings(cfg.getConfigurationProperties().get(PARAM_ADMINISTRATIVE_PRINCIPALS)));
            found.retainAll(forbiddenPrincipals);
            if (!found.isEmpty()) {
                context.reportConfigurationError(cfg, "Property '" + PARAM_ADMINISTRATIVE_PRINCIPALS
                        + "' lists the principal(s) " + quote(found) + ". This would give full permissions on the whole "
                        + "repository to requests without credentials. Remove them from '"
                        + PARAM_ADMINISTRATIVE_PRINCIPALS + "'.");
            }
        }
    }

    /**
     * Returns the principals which must not be administrators: {@code everyone} and the anonymous ID that is
     * active with the user configuration of this feature.
     *
     * @param feature the feature (one run mode) to check
     * @return the forbidden principal names, in a stable order
     */
    static Set<String> getForbiddenPrincipals(final Feature feature) {
        final Set<String> forbidden = new LinkedHashSet<>();
        forbidden.add(EveryonePrincipal.NAME);

        String anonymousId = DEFAULT_ANONYMOUS_ID; // what Oak uses if nothing is configured
        for (final Configuration cfg : feature.getConfigurations()) {
            if (!USER_PID.equals(cfg.getPid())) {
                continue;
            }
            final Object configured = cfg.getConfigurationProperties().get(PARAM_ANONYMOUS_ID);
            // Oak (UserUtil.getAnonymousId -> ConfigurationParameters.getConfigValue) uses the default only when the
            // property is missing. An explicitly empty value is used as it is, so "" stays "" here as well.
            if (configured instanceof String) {
                anonymousId = (String) configured;
            }
        }
        // anonymousId is a user ID, but administrativePrincipals contains principal names. This check assumes that
        // both are the same, which holds for the account checked here: Oak creates the anonymous user in
        // UserInitializer with UserManager.createUser(anonymousId, null), and that method uses
        // new PrincipalImpl(userID) as principal, so the principal name is the user ID. (The everyone principal is
        // not a user at all; its name is the fixed EveryonePrincipal.NAME.)
        forbidden.add(anonymousId);
        return forbidden;
    }

    /**
     * Oak accepts the value as an array (the usual case), as a collection or as a single String.
     *
     * @param value the configured value, may be {@code null}
     * @return the String values; other element types are ignored
     */
    static Collection<String> toStrings(final Object value) {
        final Collection<?> values;
        if (value instanceof Object[]) {
            values = Arrays.asList((Object[]) value);
        } else if (value instanceof Collection) {
            values = (Collection<?>) value;
        } else if (value instanceof String) {
            values = Collections.singleton(value);
        } else {
            return Collections.emptyList();
        }
        final List<String> strings = new ArrayList<>();
        for (final Object element : values) {
            if (element instanceof String) {
                strings.add((String) element);
            }
        }
        return strings;
    }

    /**
     * @param names principal names
     * @return the names in single quotes, separated by a comma, e.g. {@code 'everyone', 'anonymous'}
     */
    private static String quote(final Collection<String> names) {
        final List<String> quoted = new ArrayList<>();
        for (final String name : names) {
            quoted.add("'" + name + "'");
        }
        return String.join(", ", quoted);
    }
}
