package tn.supcom.edusecure.api;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Flow;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class BoundedBodySubscriberTest {

    private static final class TestSubscription
            implements Flow.Subscription {

        boolean cancelled;
        long requested;

        @Override
        public void request(long n) {
            requested += n;
        }

        @Override
        public void cancel() {
            cancelled = true;
        }
    }

    @Test
    void acceptsNormalResponse() throws Exception {

        var subscriber = new BoundedBodySubscriber(8192);
        var subscription = new TestSubscription();

        subscriber.onSubscribe(subscription);

        subscriber.onNext(List.of(ByteBuffer.wrap(
                "valid-response".getBytes(StandardCharsets.UTF_8))));

        subscriber.onComplete();

        assertEquals("valid-response",
                subscriber.getBody().toCompletableFuture()
                        .get(1, TimeUnit.SECONDS));

        assertFalse(subscription.cancelled);
    }

    @Test
    void acceptsExactSizeLimit() throws Exception {

        var subscriber = new BoundedBodySubscriber(8192);
        var subscription = new TestSubscription();

        subscriber.onSubscribe(subscription);
        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[8192])));
        subscriber.onComplete();

        assertEquals(8192,
                subscriber.getBody().toCompletableFuture()
                        .get(1, TimeUnit.SECONDS).length());

        assertFalse(subscription.cancelled);
    }

    @Test
    void rejectsOversizedResponse() {

        var subscriber = new BoundedBodySubscriber(8192);
        var subscription = new TestSubscription();

        subscriber.onSubscribe(subscription);
        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[8193])));

        assertTrue(subscription.cancelled);

        assertThrows(ExecutionException.class,
                () -> subscriber.getBody().toCompletableFuture()
                        .get(1, TimeUnit.SECONDS));
    }

    @Test
    void rejectsCumulativeOverflow() {

        var subscriber = new BoundedBodySubscriber(8192);
        var subscription = new TestSubscription();

        subscriber.onSubscribe(subscription);

        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[4096])));
        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[4096])));

        assertFalse(subscription.cancelled);

        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[1])));

        assertTrue(subscription.cancelled);

        assertThrows(ExecutionException.class,
                () -> subscriber.getBody().toCompletableFuture()
                        .get(1, TimeUnit.SECONDS));
    }

    @Test
    void rejectsInvalidLimit() {
        assertThrows(IllegalArgumentException.class,
                () -> new BoundedBodySubscriber(0));
    }

    @Test
    void propagatesTransportError() {

        var subscriber = new BoundedBodySubscriber(8192);

        subscriber.onSubscribe(new TestSubscription());
        subscriber.onError(new IllegalStateException("Transport error"));

        assertThrows(ExecutionException.class,
                () -> subscriber.getBody().toCompletableFuture()
                        .get(1, TimeUnit.SECONDS));
    }
}
