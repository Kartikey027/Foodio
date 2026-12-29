create table account (
 id uuid primary key,
 name varchar(100) not null,
 email varchar(254) not null unique,
 password_hash varchar(100) not null,
 role varchar(32) not null check(role in ('CUSTOMER','ADMIN','RESTAURANT_OWNER','DELIVERY_PARTNER')),
 revision bigint not null default 0
);
