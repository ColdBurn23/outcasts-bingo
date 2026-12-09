package com.clanbingo;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.BufferedSource;

/**
 * Listens to one live board with Firebase's streaming REST API. The server sends the whole board once and then
 * only the changes, so everyone sees updates within a second without downloading the board over and over.
 */
@Slf4j
class LiveStream
{
	private final OkHttpClient http;
	private final Gson gson;
	private final String base;
	private final String boardId;
	private final Consumer<JsonObject> onChange;
	private final Consumer<String> onError;

	private volatile boolean running = true;
	private volatile Call call;
	private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
	private long backoff = 2000;
	/** The board as the server last told us. Only touched on the stream thread. */
	private JsonObject tree = new JsonObject();

	LiveStream(OkHttpClient http, Gson gson, String base, String boardId, Consumer<JsonObject> onChange, Consumer<String> onError)
	{
		this.http = http.newBuilder()
			.connectTimeout(10, TimeUnit.SECONDS)
			.readTimeout(90, TimeUnit.SECONDS) // the server sends a keep-alive every 30 seconds
			.build();
		this.gson = gson;
		this.base = base;
		this.boardId = boardId;
		this.onChange = onChange;
		this.onError = onError;
	}

	String getBoardId()
	{
		return boardId;
	}

	String getBase()
	{
		return base;
	}

	void start()
	{
		executor.execute(this::attempt);
	}

	void stop()
	{
		running = false;
		Call c = call;
		if (c != null)
		{
			c.cancel();
		}
		executor.shutdownNow();
	}

	/** One connection. When it drops, tries again later (2s, 4s, ... up to 30s). */
	private void attempt()
	{
		if (!running)
		{
			return;
		}
		try
		{
			listen();
		}
		catch (IOException | RuntimeException e)
		{
			if (!running)
			{
				return;
			}
			log.debug("Live board stream dropped", e);
			onError.accept(e.getMessage() == null ? e.toString() : e.getMessage());
		}
		if (running)
		{
			try
			{
				executor.schedule(this::attempt, backoff, TimeUnit.MILLISECONDS);
			}
			catch (java.util.concurrent.RejectedExecutionException e)
			{
				return; // stopped meanwhile
			}
			backoff = Math.min(30_000, backoff * 2);
		}
	}

	private void listen() throws IOException
	{
		HttpUrl url = HttpUrl.parse(base).newBuilder().addPathSegment("boards").addPathSegment(boardId + ".json").build();
		Request request = new Request.Builder().url(url).header("Accept", "text/event-stream").get().build();
		Call c = http.newCall(request);
		call = c;
		try (Response response = c.execute())
		{
			if (!response.isSuccessful() || response.body() == null)
			{
				throw new IOException("the database said " + response.code()
					+ (response.code() == 401 || response.code() == 403 ? " (check its rules allow reading and writing)" : ""));
			}
			backoff = 2000;
			BufferedSource source = response.body().source();
			String event = null;
			StringBuilder data = new StringBuilder();
			while (running)
			{
				String line = source.readUtf8Line();
				if (line == null)
				{
					throw new IOException("the database closed the connection");
				}
				if (line.startsWith("event:"))
				{
					event = line.substring(6).trim();
				}
				else if (line.startsWith("data:"))
				{
					data.append(line.substring(5).trim());
				}
				else if (line.isEmpty())
				{
					if (event != null)
					{
						handle(event, data.toString());
					}
					event = null;
					data.setLength(0);
				}
			}
		}
	}

	private void handle(String event, String data) throws IOException
	{
		switch (event)
		{
			case "put":
			case "patch":
			{
				JsonObject msg = gson.fromJson(data, JsonObject.class);
				String path = msg.get("path").getAsString();
				JsonElement value = msg.get("data");
				if (event.equals("put"))
				{
					tree = apply(tree, path, value);
				}
				else if (value != null && value.isJsonObject())
				{
					for (Map.Entry<String, JsonElement> e : value.getAsJsonObject().entrySet())
					{
						tree = apply(tree, path.endsWith("/") ? path + e.getKey() : path + "/" + e.getKey(), e.getValue());
					}
				}
				onChange.accept(tree.deepCopy());
				break;
			}
			case "cancel":
				throw new IOException("the database stopped sending updates (check its rules)");
			case "auth_revoked":
				throw new IOException("the database refused access");
			default:
				// keep-alive
		}
	}

	/** Sets (or, for null, removes) the value at a path like /progress/Josh/kill-zulrah-x50. */
	static JsonObject apply(JsonObject root, String path, JsonElement value)
	{
		boolean remove = value == null || value.isJsonNull();
		String[] parts = path.split("/");
		int first = 0;
		while (first < parts.length && parts[first].isEmpty())
		{
			first++;
		}
		if (first >= parts.length)
		{
			return remove || !value.isJsonObject() ? new JsonObject() : value.getAsJsonObject().deepCopy();
		}
		JsonElement node = root;
		for (int i = first; i < parts.length - 1; i++)
		{
			JsonElement next = child(node, parts[i]);
			if (next == null || !(next.isJsonObject() || next.isJsonArray()))
			{
				if (remove)
				{
					return root;
				}
				next = new JsonObject();
				setChild(node, parts[i], next);
			}
			node = next;
		}
		String last = parts[parts.length - 1];
		if (remove)
		{
			if (node.isJsonObject())
			{
				node.getAsJsonObject().remove(last);
			}
			else
			{
				setChild(node, last, JsonNull.INSTANCE);
			}
		}
		else
		{
			setChild(node, last, value.deepCopy());
		}
		return root;
	}

	private static JsonElement child(JsonElement node, String key)
	{
		if (node.isJsonObject())
		{
			return node.getAsJsonObject().get(key);
		}
		JsonArray a = node.getAsJsonArray();
		int i = index(key);
		return i >= 0 && i < a.size() ? a.get(i) : null;
	}

	private static void setChild(JsonElement node, String key, JsonElement value)
	{
		if (node.isJsonObject())
		{
			node.getAsJsonObject().add(key, value);
			return;
		}
		JsonArray a = node.getAsJsonArray();
		int i = index(key);
		if (i < 0)
		{
			return;
		}
		while (a.size() <= i)
		{
			a.add(JsonNull.INSTANCE);
		}
		a.set(i, value);
	}

	private static int index(String key)
	{
		try
		{
			return Integer.parseInt(key);
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}
}
