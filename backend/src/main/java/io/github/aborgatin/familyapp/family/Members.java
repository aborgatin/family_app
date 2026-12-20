package io.github.aborgatin.familyapp.family;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.member.Member;
import io.github.aborgatin.familyapp.family.member.MemberRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Members for other modules (spec #5, Modules): the current Member of an authenticated request,
 * Member lookup by id, and every Member. Removed Members are never returned.
 */
@Service
public class Members {

  private final MemberRepository members;

  Members(MemberRepository members) {
    this.members = members;
  }

  /**
   * The Member this request is logged in as, or {@code 401 auth.required} when it is not logged in
   * or its Member has been removed meanwhile.
   */
  @Transactional(readOnly = true)
  public MemberSummary current() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null
        || !authentication.isAuthenticated()
        || authentication instanceof AnonymousAuthenticationToken) {
      throw authRequired();
    }
    // The session's principal is named by the Member id (family.auth.AuthenticatedMember).
    return byId(UUID.fromString(authentication.getName())).orElseThrow(Members::authRequired);
  }

  /** The Member with this id, or empty when there is none or it has been removed. */
  @Transactional(readOnly = true)
  public Optional<MemberSummary> byId(UUID id) {
    return members.findByIdAndDeletedFalse(id).map(Members::summary);
  }

  /** Every Member, removed ones left out. */
  @Transactional(readOnly = true)
  public List<MemberSummary> all() {
    return members.findByDeletedFalseOrderByDisplayNameAscEmailAsc().stream()
        .map(Members::summary)
        .toList();
  }

  /** Every Member with the Developer switch on (spec #189), removed ones left out. */
  @Transactional(readOnly = true)
  public List<MemberSummary> developers() {
    return members.findByDeletedFalseOrderByDisplayNameAscEmailAsc().stream()
        .filter(Member::developer)
        .map(Members::summary)
        .toList();
  }

  /**
   * Whether the Member's Notifications switch is on (spec #104); {@code false} for an unknown or
   * removed Member.
   */
  @Transactional(readOnly = true)
  public boolean notificationsEnabled(UUID id) {
    return members.findByIdAndDeletedFalse(id).map(Member::notificationsEnabled).orElse(false);
  }

  static MemberSummary summary(Member member) {
    return new MemberSummary(member.id(), member.displayName(), member.grammaticalGender().name());
  }

  private static ApiException authRequired() {
    return new ApiException(HttpStatus.UNAUTHORIZED, "auth.required");
  }
}
