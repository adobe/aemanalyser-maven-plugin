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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;

import org.apache.sling.feature.ArtifactId;
import org.apache.sling.feature.Configuration;
import org.apache.sling.feature.Feature;
import org.apache.sling.feature.analyser.task.AnalyserTask;
import org.apache.sling.feature.analyser.task.AnalyserTaskContext;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class AdministrativePrincipalsAnalyserTaskTest {

    private static final String AUTHORIZATION_PID = "org.apache.jackrabbit.oak.security.authorization.AuthorizationConfigurationImpl";

    private static final String USER_PID = "org.apache.jackrabbit.oak.security.user.UserConfigurationImpl";

    private AnalyserTaskContext ctx;

    private Feature feature;

    @Before public void setUp() {
        ctx = Mockito.mock(AnalyserTaskContext.class);
        feature = new Feature(ArtifactId.parse("g:a:1"));
        Mockito.when(ctx.getFeature()).thenReturn(feature);
    }

    /** Adds an authorization configuration with the given administrative principals to the feature. */
    private Configuration addAuthorization(final String pid, final Object principals) {
        final Configuration cfg = new Configuration(pid);
        cfg.getProperties().put("administrativePrincipals", principals);
        feature.getConfigurations().add(cfg);
        return cfg;
    }

    /** Adds a user configuration with the given anonymous ID to the feature. */
    private void addUserConfiguration(final String anonymousId) {
        final Configuration cfg = new Configuration(USER_PID);
        cfg.getProperties().put("anonymousId", anonymousId);
        feature.getConfigurations().add(cfg);
    }

    /** Runs the task and returns the single error message reported for the configuration. */
    private String executeAndGetError(final Configuration cfg) throws Exception {
        new AdministrativePrincipalsAnalyserTask().execute(ctx);
        final ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        Mockito.verify(ctx).getFeature();
        Mockito.verify(ctx).reportConfigurationError(Mockito.eq(cfg), message.capture());
        Mockito.verifyNoMoreInteractions(ctx);
        return message.getValue();
    }

    /** Runs the task and checks that nothing is reported. */
    private void executeAndExpectNothing() throws Exception {
        new AdministrativePrincipalsAnalyserTask().execute(ctx);
        Mockito.verify(ctx).getFeature();
        Mockito.verifyNoMoreInteractions(ctx);
    }

    @Test public void testConstants() {
        final AnalyserTask task = new AdministrativePrincipalsAnalyserTask();
        assertEquals("aem-administrative-principals", task.getId());
        assertEquals("AEM Administrative Principals Analyser", task.getName());
    }

    @Test public void testEveryoneIsReported() throws Exception {
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"administrators", "everyone"});

        assertTrue(executeAndGetError(cfg).contains("lists the principal(s) 'everyone'."));
    }

    @Test public void testDefaultAnonymousIsReported() throws Exception {
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"anonymous"});

        assertTrue(executeAndGetError(cfg).contains("lists the principal(s) 'anonymous'."));
    }

    @Test public void testBothAreReportedInOneMessageInConfiguredOrder() throws Exception {
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"anonymous", "administrators", "everyone"});

        assertTrue(executeAndGetError(cfg).contains("lists the principal(s) 'anonymous', 'everyone'."));
    }

    @Test public void testCustomAnonymousIdIsReported() throws Exception {
        addUserConfiguration("guest");
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"guest"});

        assertTrue(executeAndGetError(cfg).contains("'guest'"));
    }

    @Test public void testDefaultAnonymousIsFineWithCustomAnonymousId() throws Exception {
        // with a custom anonymous ID the user 'anonymous' is not used for requests without credentials
        addUserConfiguration("guest");
        addAuthorization(AUTHORIZATION_PID, new String[] {"anonymous"});

        executeAndExpectNothing();
    }

    @Test public void testMissingAnonymousIdUsesDefault() throws Exception {
        // a user configuration without anonymousId: Oak uses "anonymous"
        final Configuration user = new Configuration(USER_PID);
        user.getProperties().put("defaultDepth", 2);
        feature.getConfigurations().add(user);
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"anonymous"});

        assertTrue(executeAndGetError(cfg).contains("'anonymous'"));
    }

    @Test public void testEmptyAnonymousIdIsUsedAsIs() throws Exception {
        // Oak uses an explicitly empty anonymousId as it is, not the default
        addUserConfiguration("");
        assertEquals(new LinkedHashSet<>(Arrays.asList("everyone", "")),
                AdministrativePrincipalsAnalyserTask.getForbiddenPrincipals(feature));

        // so "anonymous" is just an ordinary principal name
        addAuthorization(AUTHORIZATION_PID, new String[] {"anonymous"});
        executeAndExpectNothing();
    }

    @Test public void testEmptyAnonymousIdInAdministrativePrincipalsIsReported() throws Exception {
        addUserConfiguration("");
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, new String[] {"administrators", ""});

        assertTrue(executeAndGetError(cfg).contains("lists the principal(s) ''."));
    }

    @Test public void testSingleStringValueIsChecked() throws Exception {
        final Configuration cfg = addAuthorization(AUTHORIZATION_PID, "everyone");

        assertTrue(executeAndGetError(cfg).contains("'everyone'"));
    }

    @Test public void testMatchIsExactLikeOak() throws Exception {
        addAuthorization(AUTHORIZATION_PID, new String[] {"Anonymous", " everyone", "EVERYONE"});

        executeAndExpectNothing();
    }

    @Test public void testOutOfTheBoxValueIsFine() throws Exception {
        addAuthorization(AUTHORIZATION_PID,
                new String[] {"administrators", "$[env:aemCloudAdministrators;default=administrators]"});

        executeAndExpectNothing();
    }

    @Test public void testMissingPropertyIsFine() throws Exception {
        final Configuration cfg = new Configuration(AUTHORIZATION_PID);
        cfg.getProperties().put("importBehavior", "abort");
        feature.getConfigurations().add(cfg);

        executeAndExpectNothing();
    }

    @Test public void testOtherPidsAreIgnored() throws Exception {
        addAuthorization("com.example.Other", new String[] {"everyone"});
        addAuthorization(AUTHORIZATION_PID + "~factory", new String[] {"everyone"});

        executeAndExpectNothing();
    }

    @Test public void testToStrings() {
        assertEquals(Arrays.asList("a", "b"), AdministrativePrincipalsAnalyserTask.toStrings(new String[] {"a", "b"}));
        assertEquals(Arrays.asList("a", "b"), AdministrativePrincipalsAnalyserTask.toStrings(Arrays.asList("a", "b")));
        assertEquals(Collections.singletonList("a"), AdministrativePrincipalsAnalyserTask.toStrings("a"));
        // elements which are not Strings are ignored
        assertEquals(Collections.singletonList("a"), AdministrativePrincipalsAnalyserTask.toStrings(new Object[] {"a", 1L}));
        assertTrue(AdministrativePrincipalsAnalyserTask.toStrings(null).isEmpty());
        assertTrue(AdministrativePrincipalsAnalyserTask.toStrings(42).isEmpty());
    }
}
