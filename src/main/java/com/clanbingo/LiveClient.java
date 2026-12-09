package com.clanbingo;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Talks to a Firebase Realtime Database over its REST API. Every call blocks, so only use it from the
 * plugin's sync thread, never the client thread or the Swing thread.
 */
class LiveClient
{
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	private final OkHttpClient http;
	private final Gson gson;

	LiveClient(OkHttpClient http, Gson gson)
	{
		this.http = http.newBuilder()
			.connectTimeout(10, TimeUnit.SECONDS)
			.readTimeout(15, TimeUnit.SECONDS)
			.build();
		this.gson = gson;
	}

	/** Returns the database address without a trailing slash, or null if it isn't an https address. */
	static String cleanBaseUrl(String url)
	{
		if (url == null)
		{
			return null;
		}
		String u = url.trim();
		while (u.endsWith("/"))
		{
			u = u.substring(0, u.length() - 1);
		}
		HttpUrl parsed = HttpUrl.parse(u);
		boolean local = parsed != null && (parsed.host().equals("localhost") || parsed.host().equals("127.0.0.1"));
		if (parsed == null || !(parsed.isHttps() || local) || parsed.encodedPath().length() > 1)
		{
			return null;
		}
		return u;
	}

	LiveState getBoard(String base, String boardId) throws IOException
	{
		String body = call(new Request.Builder().url(url(base, "boards/" + boardId)).get().build());
		LiveState s = body == null || body.equals("null") ? null : gson.fromJson(body, LiveState.class);
		return s == null ? null : s.normalize();
	}

	String getJson(String base, String path) throws IOException
	{
		return call(new Request.Builder().url(url(base, path)).get().build());
	}

	void put(String base, String path, Object value) throws IOException
	{
		String json = value == null ? "null" : gson.toJson(value);
		call(new Request.Builder().url(url(base, path)).put(RequestBody.create(JSON, json)).build());
	}

	/** Changes only the given children of a path. */
	void patch(String base, String path, Object value) throws IOException
	{
		call(new Request.Builder().url(url(base, path)).patch(RequestBody.create(JSON, gson.toJson(value))).build());
	}

	/** Adds a child with a new unique key and returns that key. */
	String post(String base, String path, Object value) throws IOException
	{
		String body = call(new Request.Builder().url(url(base, path)).post(RequestBody.create(JSON, gson.toJson(value))).build());
		JsonObject o = gson.fromJson(body, JsonObject.class);
		return o != null && o.has("name") ? o.get("name").getAsString() : null;
	}

	void delete(String base, String path) throws IOException
	{
		call(new Request.Builder().url(url(base, path)).delete().build());
	}

	private String call(Request request) throws IOException
	{
		try (Response response = http.newCall(request).execute())
		{
			ResponseBody body = response.body();
			String text = body == null ? null : body.string();
			if (!response.isSuccessful())
			{
				throw new IOException("the database said " + response.code()
					+ (response.code() == 401 || response.code() == 403 ? " (check its rules allow reading and writing)" : ""));
			}
			return text;
		}
	}

	private static HttpUrl url(String base, String path)
	{
		HttpUrl.Builder b = HttpUrl.parse(base).newBuilder();
		String[] parts = path.split("/");
		for (int i = 0; i < parts.length; i++)
		{
			b.addPathSegment(i == parts.length - 1 ? parts[i] + ".json" : parts[i]);
		}
		return b.build();
	}
}
