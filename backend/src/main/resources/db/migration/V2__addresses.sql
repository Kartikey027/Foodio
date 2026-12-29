create table address (
    id uuid primary key,
    account_id uuid not null references account(id) on delete cascade,
    label varchar(40) not null,
    street varchar(200) not null,
    city varchar(80) not null,
    postal_code varchar(12) not null
);
create index address_owner on address(account_id);
