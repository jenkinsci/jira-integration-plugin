package org.marvelution.jji.security.csrf;

import java.io.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.marvelution.jji.security.SyncTokenPaths;

import hudson.*;
import hudson.security.csrf.*;

@Extension
public class JiraIntegrationCrumbExclusion
		extends CrumbExclusion
{

	@Override
	public boolean process(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain chain)
			throws IOException, ServletException
	{
		if (SyncTokenPaths.isCrumbExempt(request))
		{
			chain.doFilter(request, response);
			return true;
		}

		return false;
	}
}
