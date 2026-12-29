alter table account add column enabled boolean default true not null;
alter table audit add column reason varchar(200);
create index audit_recent on audit(occurred desc);
create index purchase_recent on purchase(created desc);
create index purchase_customer on purchase(customer,created desc);
create table review (
 order_id uuid primary key references purchase(id),
 restaurant_id uuid not null references restaurant(id),
 stars integer not null check(stars between 1 and 5),
 comment_text varchar(500) not null,
 visible boolean default true not null,
 created timestamp with time zone default current_timestamp not null
);
create index public_reviews on review(restaurant_id,visible,created desc);
create index review_recent on review(created desc);
