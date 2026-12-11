package com.wonjaego.member;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class MemberPrincipal implements UserDetails {

    private final Member member;
    private final boolean admin;

    // admin: 로그인 시점에 관리자 아이디 목록(AdminAccounts)에 들었는지 — 모든 Member는 SELLER, 관리자는 ADMIN을 더 받는다.
    // 로그인 때 정해지므로 목록에서 아이디를 빼도 이미 열린 세션은 다시 로그인(또는 재시작)할 때까지 ADMIN을 유지한다.
    public MemberPrincipal(Member member, boolean admin) {
        this.member = member;
        this.admin = admin;
    }

    public Member getMember() {
        return member;
    }

    public Long getMemberId() {
        return member.getId();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (admin) {
            return List.of(new SimpleGrantedAuthority("ROLE_SELLER"), new SimpleGrantedAuthority("ROLE_ADMIN"));
        }
        return List.of(new SimpleGrantedAuthority("ROLE_SELLER"));
    }

    @Override
    public String getPassword() {
        return member.getPassword();
    }

    @Override
    public String getUsername() {
        return member.getUsername();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
