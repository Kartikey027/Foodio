alter table purchase add column driver uuid references account(id);
alter table purchase add constraint valid_stage check(status in
 ('PAYMENT_PENDING','PAYMENT_FAILED','PLACED','CANCELLED','RESTAURANT_ACCEPTED','PREPARING','READY_FOR_PICKUP','ASSIGNED','DRIVER_ACCEPTED','PICKED_UP','DELIVERED'));
create index driver_queue on purchase(driver,status);
alter table payment add constraint valid_payment check(status in ('PENDING','FAILED','SUCCEEDED','REFUND_PENDING','REFUNDED'));
