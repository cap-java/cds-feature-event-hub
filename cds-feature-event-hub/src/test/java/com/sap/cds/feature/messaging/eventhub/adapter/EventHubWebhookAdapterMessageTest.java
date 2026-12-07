package com.sap.cds.feature.messaging.eventhub.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.sap.cds.feature.messaging.eventhub.adapter.EventHubWebhookAdapter.Message;
import com.sap.cds.services.ServiceException;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;

class EventHubWebhookAdapterMessageTest {

	private static final int MAX = EventHubWebhookAdapter.MAX_BODY_SIZE;

	@Test
	void bodyWithinLimitIsAccepted() {
		Message message = new Message(request(new RepeatingStream(MAX), -1), false);
		assertEquals(MAX, ((String) message.getDataMap().get("message")).length());
	}

	@Test
	void bodyExceedingLimitWithoutContentLengthIsRejected() {
		HttpServletRequest req = request(new RepeatingStream(MAX + 1), -1);
		ServiceException e = assertThrows(ServiceException.class, () -> new Message(req, false));
		assertEquals(413, e.getErrorStatus().getHttpStatus());
	}

	@Test
	void declaredContentLengthExceedingLimitIsRejectedWithoutReadingBody() {
		HttpServletRequest req = request(new InputStream() {
			@Override
			public int read() throws IOException {
				throw new IOException("body must not be read");
			}
		}, MAX + 1L);
		ServiceException e = assertThrows(ServiceException.class, () -> new Message(req, false));
		assertEquals(413, e.getErrorStatus().getHttpStatus());
	}

	private static HttpServletRequest request(InputStream body, long contentLength) {
		ServletInputStream in = new ServletInputStream() {
			@Override
			public int read() throws IOException {
				return body.read();
			}

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				return body.read(b, off, len);
			}

			@Override
			public boolean isFinished() {
				return false;
			}

			@Override
			public boolean isReady() {
				return true;
			}

			@Override
			public void setReadListener(ReadListener listener) {
				// not needed
			}
		};
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
				new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> switch (method.getName()) {
					case "getInputStream" -> in;
					case "getContentLengthLong" -> contentLength;
					case "getHeaderNames" -> Collections.emptyEnumeration();
					default -> null;
				});
	}

	// Streams n 'a' bytes without allocating them up front
	private static class RepeatingStream extends InputStream {
		private int remaining;

		RepeatingStream(int n) {
			this.remaining = n;
		}

		@Override
		public int read() {
			return remaining-- > 0 ? 'a' : -1;
		}

		@Override
		public int read(byte[] b, int off, int len) {
			if (remaining <= 0) {
				return -1;
			}
			int n = Math.min(len, remaining);
			Arrays.fill(b, off, off + n, (byte) 'a');
			remaining -= n;
			return n;
		}
	}
}
