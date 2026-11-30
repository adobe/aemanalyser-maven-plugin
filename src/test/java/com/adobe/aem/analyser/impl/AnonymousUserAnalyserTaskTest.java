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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.apache.sling.feature.ArtifactId;
import org.apache.sling.feature.Configuration;
import org.apache.sling.feature.Feature;
import org.apache.sling.feature.analyser.task.AnalyserTask;
import org.apache.sling.feature.analyser.task.AnalyserTaskContext;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

public class AnonymousUserAnalyserTaskTest {

    private static final String PID = "org.apache.sling.engine.impl.auth.SlingAuthenticator";

    private AnalyserTaskContext ctx;

    private Feature feature;

    @Before public void setUp() {
        ctx = Mockito.mock(AnalyserTaskContext.class);
        feature = new Feature(ArtifactId.parse("g:a:1"));
        Mockito.when(ctx.getFeature()).thenReturn(feature);
    }

    /** Adds an authenticator configuration with the given anonymous user to the feature. */
    private Configuration addAuthenticator(final String pid, final Object anonymousUser) {
        final Configuration cfg = new Configuration(pid);
        cfg.getProperties().put("sling.auth.anonymous.user", anonymousUser);
        cfg.getProperties().put("sling.auth.anonymous.password", "secret-password-value");
        feature.getConfigurations().add(cfg);
        return cfg;
    }

    @Test public void testConstants() {
        final AnalyserTask task = new AnonymousUserAnalyserTask();
        assertEquals("aem-anonymous-user", task.getId());
        assertEquals("AEM Anonymous User Analyser", task.getName());
    }

    @Test public void testAdminIsReportedWithoutPassword() throws Exception {
        final Configuration cfg = addAuthenticator(PID, "admin");

        new AnonymousUserAnalyserTask().execute(ctx);

        final ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        Mockito.verify(ctx).getFeature();
        Mockito.verify(ctx).reportConfigurationError(Mockito.eq(cfg), message.capture());
        Mockito.verifyNoMoreInteractions(ctx);
        assertTrue(message.getValue().contains("'sling.auth.anonymous.user' is set to 'admin'"));
        // the password must never end up in the build log
        assertFalse(message.getValue().contains("secret-password-value"));
    }

    @Test public void testAdminIgnoringCaseAndSpaces() throws Exception {
        final Configuration cfg = addAuthenticator(PID, " Admin ");

        new AnonymousUserAnalyserTask().execute(ctx);

        Mockito.verify(ctx).reportConfigurationError(Mockito.eq(cfg), Mockito.anyString());
    }

    @Test public void testOtherUsersAreFine() throws Exception {
        addAuthenticator(PID, "anonymous");

        new AnonymousUserAnalyserTask().execute(ctx);

        Mockito.verify(ctx).getFeature();
        Mockito.verifyNoMoreInteractions(ctx);
    }

    @Test public void testMissingPropertyIsFine() throws Exception {
        final Configuration cfg = new Configuration(PID);
        cfg.getProperties().put("auth.sudo.cookie", "sling.sudo");
        feature.getConfigurations().add(cfg);

        new AnonymousUserAnalyserTask().execute(ctx);

        Mockito.verify(ctx).getFeature();
        Mockito.verifyNoMoreInteractions(ctx);
    }

    @Test public void testOtherPidsAreIgnored() throws Exception {
        addAuthenticator("com.example.Other", "admin");
        addAuthenticator(PID + "~factory", "admin"); // a factory configuration is not the authenticator

        new AnonymousUserAnalyserTask().execute(ctx);

        Mockito.verify(ctx).getFeature();
        Mockito.verifyNoMoreInteractions(ctx);
    }

    @Test public void testIsForbiddenUser() {
        assertTrue(AnonymousUserAnalyserTask.isForbiddenUser("admin"));
        assertTrue(AnonymousUserAnalyserTask.isForbiddenUser("ADMIN"));
        assertTrue(AnonymousUserAnalyserTask.isForbiddenUser("\tadmin\n"));
        assertFalse(AnonymousUserAnalyserTask.isForbiddenUser("administrator"));
        assertFalse(AnonymousUserAnalyserTask.isForbiddenUser("ad min"));
        assertFalse(AnonymousUserAnalyserTask.isForbiddenUser(""));
        assertFalse(AnonymousUserAnalyserTask.isForbiddenUser(null));
        // the property is a String: other types are ignored
        assertFalse(AnonymousUserAnalyserTask.isForbiddenUser(new String[] {"admin"}));
    }
}
