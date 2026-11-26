package github.daniellaur.dmgplus.client.microgame;

/** What a team game can see of the other teams: the live standings sent by the server. */
public interface TeamLink {

    /**
     * Latest standings; never null. In score games each team's {@code progress} is its average
     * score times 10 (one decimal), {@code goal} is 0, and {@code place} is its current rank.
     */
    TeamBoard board();
}
