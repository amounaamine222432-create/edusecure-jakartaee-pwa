package tn.supcom.edusecure.api;

import java.io.ByteArrayOutputStream;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

final class BoundedBodySubscriber
        implements HttpResponse.BodySubscriber<String> {

    private final int limit;
    private final ByteArrayOutputStream buffer;
    private final CompletableFuture<String> result =
            new CompletableFuture<>();

    private Flow.Subscription subscription;

    BoundedBodySubscriber(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("Invalid body limit");
        }

        this.limit = limit;
        this.buffer = new ByteArrayOutputStream(
                Math.min(limit, 1024));
    }

    @Override
    public CompletionStage<String> getBody() {
        return result;
    }

    @Override
    public void onSubscribe(Flow.Subscription subscription) {
        if (this.subscription != null) {
            subscription.cancel();
            return;
        }

        this.subscription = subscription;
        subscription.request(1);
    }

    @Override
    public void onNext(List<ByteBuffer> items) {

        if (result.isDone()) {
            return;
        }

        for (ByteBuffer item : items) {

            if (item.remaining() > limit - buffer.size()) {
                subscription.cancel();
                result.completeExceptionally(
                        new IllegalStateException(
                                "IAM response exceeds size limit"));
                return;
            }

            byte[] bytes = new byte[item.remaining()];
            item.get(bytes);
            buffer.writeBytes(bytes);
        }

        subscription.request(1);
    }

    @Override
    public void onError(Throwable error) {
        result.completeExceptionally(error);
    }

    @Override
    public void onComplete() {
        result.complete(
                buffer.toString(StandardCharsets.UTF_8));
    }
}
