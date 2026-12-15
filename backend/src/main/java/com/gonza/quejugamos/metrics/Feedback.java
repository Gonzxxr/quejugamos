package com.gonza.quejugamos.metrics;

/** "¿Les gustó?" (D-26): que se pregunta y que se puede contestar. */
public final class Feedback {

    private Feedback() {
    }

    /** Si llego a las 2 horas se pregunta si le gusto; si no llego en los 14 dias, que paso. */
    public enum Question {
        LIKED, WHY_NOT
    }

    public enum Answer {
        LOVED(Question.LIKED),
        OK(Question.LIKED),
        NOT_FOR_ME(Question.LIKED),
        NOT_BOUGHT(Question.WHY_NOT),
        TOO_EXPENSIVE(Question.WHY_NOT),
        NO_ONE(Question.WHY_NOT),
        DOESNT_RUN(Question.WHY_NOT),
        CHANGED_MIND(Question.WHY_NOT),
        OTHER(Question.WHY_NOT),
        /** "Prefiero no responder": cierra la pregunta para siempre y no cuenta como motivo. */
        DECLINED(Question.WHY_NOT);

        private final Question question;

        Answer(Question question) {
            this.question = question;
        }

        public Question question() {
            return question;
        }
    }

    /** Lo que la app muestra en la tarjeta. @param minutesPlayed minutos jugados desde que lo eligio */
    public record Pending(long gameId, String gameName, String coverUrl, Question question, int minutesPlayed) {
    }
}
