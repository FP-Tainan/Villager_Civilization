package net.villagercivilization.request;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Um pedido do quadro (seção 10): quem pede, o que quer, até quando e o que dá em troca.
 * O alvo é um id de registro: de item, para uma entrega; de tipo de entidade, para um abate.
 * O pedido de descoberta não tem alvo: vale qualquer vila que a do pedido ainda não conheça.
 * O alvo do pedido de estrada é o id da vila a ligar. Ele não tem prazo: {@link #NO_DEADLINE}.
 */
public final class RequestData {

    /** O prazo de um pedido que não vence. */
    public static final long NO_DEADLINE = Long.MAX_VALUE;

    /** O que o pedido quer. O id é salvo em disco e vai para a tela. */
    public enum Kind {
        /** Entregar itens no quadro. */
        DELIVER,
        /** Abater criaturas perto da vila, depois de aceitar o pedido. */
        SLAY,
        /** Visitar uma vila que a do pedido não conhece e voltar para registrar. */
        DISCOVER,
        /** Ligar a vila a outra: por uma estrada completa, ou com um porto em cada uma. */
        ROAD,
        /** Abater saqueadores nas estradas, depois de aceitar o pedido. */
        PATROL,
        /** Construir uma casa na vila e lavrar a escritura dela: uma família sem casa se muda para lá. */
        BUILD;

        public static final Codec<Kind> CODEC = Codec.STRING.xmap(Kind::byId, Kind::id);

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(String id) {
            for (Kind kind : values()) {
                if (kind.id().equals(id)) {
                    return kind;
                }
            }
            return DELIVER;
        }
    }

    /** Os estados da seção 10: aberta, aceita, concluída, expirada ou cancelada. */
    public enum State {
        OPEN, ACCEPTED, DONE, EXPIRED, CANCELLED;

        public static final Codec<State> CODEC = Codec.STRING.xmap(State::byId, State::id);

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static State byId(String id) {
            for (State state : values()) {
                if (state.id().equals(id)) {
                    return state;
                }
            }
            return CANCELLED;
        }

        public boolean active() {
            return this == OPEN || this == ACCEPTED;
        }
    }

    public static final Codec<RequestData> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(RequestData::id),
            CitizenProfile.UUID_CODEC.fieldOf("village").forGetter(RequestData::village),
            CitizenProfile.UUID_CODEC.fieldOf("requester").forGetter(RequestData::requester),
            Kind.CODEC.fieldOf("kind").forGetter(RequestData::kind),
            Codec.STRING.fieldOf("target").forGetter(RequestData::target),
            Codec.INT.fieldOf("amount").forGetter(RequestData::amount),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(RequestData::progress),
            Codec.INT.fieldOf("emeralds").forGetter(RequestData::emeralds),
            Codec.INT.fieldOf("friendship").forGetter(RequestData::friendship),
            Codec.STRING.optionalFieldOf("reason", "").forGetter(RequestData::reason),
            State.CODEC.fieldOf("state").forGetter(RequestData::state),
            CitizenProfile.UUID_CODEC.optionalFieldOf("accepted_by").forGetter(RequestData::acceptedBy),
            Codec.LONG.fieldOf("created_at").forGetter(RequestData::createdAt),
            Codec.LONG.fieldOf("deadline").forGetter(RequestData::deadline)
    ).apply(i, RequestData::new));

    private final UUID id;
    private final UUID village;
    private final UUID requester;
    private final Kind kind;
    private final String target;
    private final int amount;
    private int progress;
    private final int emeralds;
    private final int friendship;
    private final String reason;
    private State state;
    private Optional<UUID> acceptedBy;
    private final long createdAt;
    private long deadline;

    public RequestData(UUID id, UUID village, UUID requester, Kind kind, String target, int amount, int progress,
                       int emeralds, int friendship, String reason, State state, Optional<UUID> acceptedBy,
                       long createdAt, long deadline) {
        this.id = id;
        this.village = village;
        this.requester = requester;
        this.kind = kind;
        this.target = target;
        this.amount = amount;
        this.progress = progress;
        this.emeralds = emeralds;
        this.friendship = friendship;
        this.reason = reason;
        this.state = state;
        this.acceptedBy = acceptedBy;
        this.createdAt = createdAt;
        this.deadline = deadline;
    }

    public UUID id() {
        return id;
    }

    public UUID village() {
        return village;
    }

    /** O cidadão que fez o pedido (UUID lógico). */
    public UUID requester() {
        return requester;
    }

    public Kind kind() {
        return kind;
    }

    public String target() {
        return target;
    }

    public int amount() {
        return amount;
    }

    /** Quanto do pedido já foi cumprido. Só os abates avançam aos poucos; a entrega é de uma vez. */
    public int progress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = Math.clamp(progress, 0, amount);
    }

    public int emeralds() {
        return emeralds;
    }

    /** Quanto a opinião do solicitante sobre o jogador sobe ao concluir. */
    public int friendship() {
        return friendship;
    }

    /** O motivo do pedido: sufixo de {@code villagercivilization.request.reason.<motivo>}. */
    public String reason() {
        return reason;
    }

    public State state() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    /** O jogador que aceitou; o pedido é só dele até concluir, desistir ou vencer. */
    public Optional<UUID> acceptedBy() {
        return acceptedBy;
    }

    public void setAcceptedBy(Optional<UUID> acceptedBy) {
        this.acceptedBy = acceptedBy;
    }

    public long createdAt() {
        return createdAt;
    }

    /** O tick de jogo em que o pedido vence: aberto, some do quadro; aceito, é dado por descumprido. */
    public long deadline() {
        return deadline;
    }

    public void setDeadline(long deadline) {
        this.deadline = deadline;
    }

    public boolean timeless() {
        return deadline == NO_DEADLINE;
    }

    public boolean complete() {
        return progress >= amount;
    }
}
